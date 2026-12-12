package app.voicepanel.features.calls

import android.provider.CallLog
import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler
import app.voicepanel.core.Templates

/** Words that mean a command belongs to another app, so plain call/SMS handlers stay out of it. */
internal val OTHER_APPS = Regex("\\b(whatsapp|telegram|signal|instagram|insta|messenger|facebook|email|mail|gmail|skype|zoom|meet|duo|video)\\b")

/** "call mom", "call rahul on speaker", "call 98765 43210", "dial dad's mobile", "mummy ko call karo". */
object DialHandler : TemplateHandler(
    "[make a] [phone] (call|dial|phone|ring) [to] {name} (on|with|in) [the] (speaker|speakerphone|loudspeaker|loud speaker)",
    "[make a] [phone] (call|dial|phone|ring) [to] {name} speaker (on|pe|par)",
    "{name} ko speaker (on|pe|par) (call|phone) (karo|lagao|kar do)",
    "[make a] [phone] (call|dial|phone|ring) [to] {name}",
    "give {name} a (call|ring)",
    "{name} ko (call|phone|fone) (karo|lagao|kar do|laga do|milao)",
    "{name} ko (call|phone|fone)",
) {
    override val id = "calls.dial"
    override val examples = listOf("call mom", "call Rahul on speaker", "call 98765 43210")

    /** Slot values that are really other commands ("call back", "call kaat do"). */
    private val NOT_NAMES = Regex("^(back|me|it|again|log|history|the last (number|person)|last number|kaat do|kaato|kato|cut|end|uthao|utha lo|.*\\bcall\\b.*)$")

    override fun match(command: Command): Match? {
        if (OTHER_APPS.containsMatchIn(command.text)) return null
        val slots = templates.match(command.text) ?: return null
        val name = slots["name"] ?: return null
        if (NOT_NAMES.matches(name)) return null
        val speaker = command.text.contains("speaker") && !name.contains("speaker")
        return Match(1.0, slots + ("speaker" to speaker.toString()))
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val speaker = match["speaker"] == "true"
        return CallActions.resolve(match["name"]!!, ctx) { t, c -> CallActions.placeCall(c, t.number, t.name, speaker) }
    }
}

/** "answer", "pick up the call", "answer on speaker", "call uthao". */
object AnswerCallHandler : TemplateHandler(
    "(answer|pick up|pickup|accept|receive|attend) [the] [(phone|call)] [on speaker]",
    "(answer|pick up|accept|receive) [it] [on speaker]",
    "(call|phone) (uthao|utha lo|receive karo|utha do)",
) {
    override val id = "calls.answer"
    override val priority = 10
    override val examples = listOf("answer the call", "answer on speaker")

    override fun match(command: Command): Match? {
        if (OTHER_APPS.containsMatchIn(command.text)) return null
        return super.match(command)
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        CallActions.answer(ctx, speaker = command.text.contains("speaker"))
}

/** "hang up", "end the call", "reject the call", "call kaat do". */
object EndCallHandler : TemplateHandler(
    "(hang up|hangup|disconnect|end|cut|stop|reject|decline|drop) [the] [(phone|call)]",
    "(end|cut|disconnect|reject|decline) (it|this call|the call)",
    "(call|phone) (kaat do|kaato|kato|kat do|band karo|rakh do|kaat)",
) {
    override val id = "calls.end"
    override val priority = 10
    override val examples = listOf("hang up", "reject the call")

    override fun match(command: Command): Match? {
        // Bare "stop"/"end" belong to media and others; only call-specific phrases here.
        val t = command.text
        if (t == "stop" || t == "end" || t == "cut" || t == "drop") return null
        if (OTHER_APPS.containsMatchIn(t)) return null
        return super.match(command)
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        CallActions.endCall(ctx)
}

/** "speaker on" / "turn off speaker" during a call. */
object CallSpeakerHandler : TemplateHandler(
    "[(turn|switch|put)] (on|off) [the] (speaker|speakerphone|loudspeaker)",
    "[(turn|switch)] [the] (speaker|speakerphone|loudspeaker) (on|off)",
    "put [the] call on (speaker|speakerphone|loudspeaker)",
    "(take|turn) [the] call off (speaker|speakerphone|loudspeaker)",
    "speaker (on|off) karo",
) {
    override val id = "calls.speaker"
    override val examples = listOf("speaker on")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        if (!CallActions.isInCall(ctx)) return CommandResult.Failure("There's no call right now.")
        val on = !Regex("\\boff\\b").containsMatchIn(command.text)
        return if (CallActions.setSpeaker(ctx, on)) CommandResult.Success(if (on) "Speaker on." else "Speaker off.")
        else CommandResult.Failure("I couldn't switch the speaker. Tap Speaker on the call screen.")
    }
}

/** "redial", "call the last number", "call back", "call back who called me". */
object RedialHandler : CommandHandler {
    private val redial = Templates(
        "redial",
        "(call|dial) [the] last (number|dialed number|person i called)",
        "call again",
        "dobara call karo",
    )
    private val callBack = Templates(
        "call [(them|him|her)] back [on speaker]",
        "call back [the] [last] [missed] [(call|caller)] [on speaker]",
        "return [the] [last] [missed] call",
        "call [the] last (caller|missed call)",
        "call [(whoever|the person who|who)] (just called|called me|called) [on speaker]",
        "(wapas|vapas) call karo",
    )

    override val id = "calls.redial"
    override val priority = 10
    override val examples = listOf("redial", "call back")

    override fun match(command: Command): Match? {
        if (OTHER_APPS.containsMatchIn(command.text)) return null
        redial.match(command.text)?.let { return Match(1.0, mapOf("mode" to "redial")) }
        callBack.match(command.text)?.let { return Match(1.0, mapOf("mode" to "back")) }
        return null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val back = match["mode"] == "back"
        val entry = if (back) SmsActions.lastCall(
            ctx, CallLog.Calls.INCOMING_TYPE, CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE,
        ) else SmsActions.lastCall(ctx, CallLog.Calls.OUTGOING_TYPE)
        entry ?: return CommandResult.Failure(if (back) "I can't find anyone who called you." else "I can't find a number you called.")
        val who = entry.cachedName?.takeIf { it.isNotBlank() } ?: CallActions.displayName(entry.number, ctx)
        return CallActions.placeCall(ctx, entry.number, who, speaker = command.text.contains("speaker"))
    }
}

/** "who called me", "any missed calls", "kisne call kiya". */
object LastCallerHandler : TemplateHandler(
    "who (called|just called|was calling|rang) [me]",
    "who (was|is) the last (caller|call)",
    "[(did i have|do i have|any|did i miss any)] missed calls",
    "(last|latest) (missed call|call|caller)",
    "kisne call kiya [tha]",
    "kiska call (aaya|aya) [tha]",
) {
    override val id = "calls.lastcaller"
    override val examples = listOf("who called me")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val e = SmsActions.lastCall(
            ctx, CallLog.Calls.INCOMING_TYPE, CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE,
        ) ?: return CommandResult.Success("No one has called you.")
        val who = e.cachedName?.takeIf { it.isNotBlank() } ?: CallActions.displayName(e.number, ctx)
        val time = CallText.spokenWhen(e.date, System.currentTimeMillis())
        val missed = e.type == CallLog.Calls.MISSED_TYPE
        val speech = if (missed) "You missed a call from $who, $time." else "$who called $time."
        return CommandResult.FollowUp("$speech Call back?") { answer, c ->
            if (answer.text.matches(YES)) {
                CallActions.placeCall(c, e.number, who, speaker = answer.text.contains("speaker"))
            } else CommandResult.Success("Okay.")
        }
    }
}

/** Short "yes" answers to a follow-up question. */
internal val YES = Regex("^(yes|yeah|yep|yup|sure|ok|okay|do it|haan|han|ha|ji|ji haan|haan ji|please|go ahead|call|call back|call him|call her|call them)( on speaker)?( please)?$")
