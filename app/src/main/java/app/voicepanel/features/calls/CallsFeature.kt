package app.voicepanel.features.calls

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * Calls and text messages: call a contact or number (optionally on speaker), redial, call back,
 * who called, answer/decline/end calls, speaker on/off, send SMS, read SMS (with reply).
 *
 * Contacts are fuzzy-matched; when several people fit, the handler asks "which one?".
 * Calls go through TelecomManager / ACTION_CALL; SMS through SmsManager (sent directly).
 * Screen taps (by label) are only a fallback for the in-call speaker and answer/end buttons.
 */
object CallsFeature : Feature {
    override val name = "Calls & SMS"
    override fun handlers(): List<CommandHandler> = listOf(
        DialHandler,
        AnswerCallHandler,
        EndCallHandler,
        CallSpeakerHandler,
        RedialHandler,
        LastCallerHandler,
        SendSmsHandler,
        ReadSmsHandler,
    )
}
