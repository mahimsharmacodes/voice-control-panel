package app.voicepanel.features.calls

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import app.voicepanel.accessibility.Selector
import app.voicepanel.core.CommandResult
import app.voicepanel.core.ContactsResolver
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.HandlerException

/** Placing, answering and ending calls, and the speakerphone. Intents and Telecom APIs first. */
internal object CallActions {

    /** Labels of the in-call speaker button in common dialers (Google, Samsung, Xiaomi...). */
    private val SPEAKER_LABELS = arrayOf("Speaker", "Speakerphone", "Loudspeaker", "स्पीकर")
    private val END_LABELS = arrayOf("End call", "Hang up", "End", "कॉल समाप्त")
    private val ANSWER_LABELS = arrayOf("Answer", "Accept", "Swipe up to answer", "उत्तर दें")

    private fun telecom(ctx: HandlerContext) = ctx.appContext.getSystemService(TelecomManager::class.java)
    private fun audio(ctx: HandlerContext) = ctx.appContext.getSystemService(AudioManager::class.java)

    /** Dial [number] right away. [speaker] asks the dialer to start on speakerphone. */
    @SuppressLint("MissingPermission")
    suspend fun placeCall(ctx: HandlerContext, number: String, who: String, speaker: Boolean): CommandResult {
        ctx.requirePermission(Manifest.permission.CALL_PHONE, "phone call")
        val uri = Uri.fromParts("tel", number, null)
        val placed = try {
            val extras = Bundle().apply { putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, speaker) }
            telecom(ctx).placeCall(uri, extras)
            true
        } catch (e: SecurityException) {
            false
        } catch (e: UnsupportedOperationException) {
            false
        }
        if (!placed && !ctx.launch(Intent(Intent.ACTION_CALL, uri))) {
            return CommandResult.Failure("I couldn't start the call.")
        }
        if (!speaker) return CommandResult.Success("Calling $who.")
        val on = setSpeaker(ctx, true, waitForCallScreen = true)
        return if (on) CommandResult.Success("Calling $who on speaker.")
        else CommandResult.Success("Calling $who. I couldn't turn on the speaker, tap Speaker on the call screen.")
    }

    @SuppressLint("MissingPermission")
    fun isInCall(ctx: HandlerContext): Boolean {
        ctx.requirePermission(Manifest.permission.READ_PHONE_STATE, "phone state")
        return telecom(ctx).isInCall
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun isRinging(ctx: HandlerContext): Boolean {
        ctx.requirePermission(Manifest.permission.READ_PHONE_STATE, "phone state")
        val tm = ctx.appContext.getSystemService(TelephonyManager::class.java)
        return tm.callState == TelephonyManager.CALL_STATE_RINGING
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    suspend fun answer(ctx: HandlerContext, speaker: Boolean): CommandResult {
        ctx.requirePermission(Manifest.permission.ANSWER_PHONE_CALLS, "answer calls")
        if (!isRinging(ctx)) return CommandResult.Failure("Nothing is ringing right now.")
        telecom(ctx).acceptRingingCall()
        // Some phones ignore the API for a moment while the ringing screen animates: tap Answer then.
        if (isRinging(ctx)) ctx.automator?.clickAny(*ANSWER_LABELS, timeoutMs = 1500, useOcr = false)
        if (!speaker) return CommandResult.Success("Answered.")
        return if (setSpeaker(ctx, true, waitForCallScreen = true)) CommandResult.Success("Answered on speaker.")
        else CommandResult.Success("Answered. I couldn't turn on the speaker.")
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    suspend fun endCall(ctx: HandlerContext): CommandResult {
        ctx.requirePermission(Manifest.permission.ANSWER_PHONE_CALLS, "answer calls")
        val ringing = isRinging(ctx)
        if (!ringing && !isInCall(ctx)) return CommandResult.Failure("There's no call right now.")
        var ended = try { telecom(ctx).endCall() } catch (e: SecurityException) { false }
        if (!ended) {
            val labels = if (ringing) arrayOf("Decline", "Reject", *END_LABELS) else END_LABELS
            ended = ctx.automator?.clickAny(*labels, timeoutMs = 2000) == true
        }
        return when {
            !ended -> CommandResult.Failure("I couldn't end the call.")
            ringing -> CommandResult.Success("Call declined.")
            else -> CommandResult.Success("Call ended.")
        }
    }

    @Suppress("DEPRECATION")
    fun isSpeakerOn(ctx: HandlerContext): Boolean {
        val am = audio(ctx)
        return if (Build.VERSION.SDK_INT >= 31) {
            am.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } else am.isSpeakerphoneOn
    }

    /**
     * Turn the call's speaker on/off. Android gives no public API for another app's call
     * audio, so: check the audio route, tap the dialer's Speaker button by its label, and as
     * a last resort (works on some Android 10/11 phones) ask AudioManager directly.
     */
    @Suppress("DEPRECATION")
    suspend fun setSpeaker(ctx: HandlerContext, on: Boolean, waitForCallScreen: Boolean = false): Boolean {
        val automator = ctx.automator
        if (waitForCallScreen && automator != null) {
            // Wait for the in-call screen; the speakerphone extra may already have applied.
            automator.waitFor(Selector.label(*SPEAKER_LABELS), timeoutMs = 7000)
        }
        if (isSpeakerOn(ctx) == on) return true
        if (automator != null && automator.clickAny(*SPEAKER_LABELS, timeoutMs = 2000)) {
            return true
        }
        val am = audio(ctx)
        if (Build.VERSION.SDK_INT < 31) {
            am.isSpeakerphoneOn = on
        } else if (on) {
            am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let { am.setCommunicationDevice(it) }
        } else {
            am.clearCommunicationDevice()
        }
        return isSpeakerOn(ctx) == on
    }

    // ---- contacts -----------------------------------------------------------------

    /** A contact we can act on; [number] is what gets dialed or texted. */
    data class Target(val name: String, val number: String)

    /**
     * Resolve a spoken name or number to one target. Unclear names get a "which one?"
     * question first; [then] runs with the picked target.
     */
    suspend fun resolve(
        spoken: String,
        ctx: HandlerContext,
        then: suspend (Target, HandlerContext) -> CommandResult,
    ): CommandResult {
        CallText.parseNumber(spoken)?.let { return then(Target(CallText.spokenNumber(it), it), ctx) }
        val (name, label) = CallText.splitLabel(spoken)
        var candidates = ctx.contacts.find(name, limit = 20)
        var wantedLabel = label
        if (candidates.isEmpty() && label != null) {   // the "label" was part of the name after all
            candidates = ctx.contacts.find(spoken, limit = 20); wantedLabel = null
        }
        val people = ctx.contacts.people(candidates)
        if (people.isEmpty()) return CommandResult.Failure("I couldn't find $spoken in your contacts.")
        CallText.decisive(people.map { it.score })?.let { i ->
            return then(target(people[i].contact, wantedLabel, ctx), ctx)
        }
        val options = people.take(3).map { it.contact }
        return CommandResult.FollowUp(
            "Which one? " + options.joinToString(", or ") { it.name } + "?",
        ) { answer, c ->
            val i = CallText.pickOption(answer.text, options.map { it.name })
                ?: return@FollowUp CommandResult.Failure("Sorry, I didn't get which one.")
            then(target(options[i], wantedLabel, c), c)
        }
    }

    /** The number to use for a person: the asked-for label, else the default, else mobile, else the first. */
    private suspend fun target(c: ContactsResolver.Contact, label: CallText.Label?, ctx: HandlerContext): Target {
        val numbers = ctx.contacts.all().filter { it.id == c.id }.ifEmpty { listOf(c) }
        val pick = label?.let { l -> numbers.firstOrNull { CallText.labelFits(it.label, l) } }
            ?: numbers.firstOrNull { it.isPrimary }
            ?: numbers.firstOrNull { CallText.labelFits(it.label, CallText.Label.MOBILE) }
            ?: numbers.first()
        return Target(pick.name, pick.number)
    }

    /** Contact name for a phone number, or null. Never throws (works without contacts permission). */
    suspend fun nameFor(number: String, ctx: HandlerContext): String? {
        if (!ctx.contacts.hasPermission()) return null
        val key = CallText.numberKey(number)
        if (key.length < 6) return null
        return try {
            ctx.contacts.all().firstOrNull { CallText.numberKey(it.number) == key }?.name
        } catch (e: HandlerException) {
            null
        }
    }

    /** "Rahul" for saved numbers, else the number read digit by digit, or the sender id ("HDFC bank"). */
    suspend fun displayName(address: String, ctx: HandlerContext): String =
        nameFor(address, ctx) ?: if (CallText.isDialable(address)) CallText.spokenNumber(address) else address
}
