package app.voicepanel.features.calls

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * Calls and text messages: call/dial a contact or number, redial, answer/end calls, send/read SMS.
 *
 * Owned by the "Calls & SMS" work. Put every handler and helper for this feature in this
 * folder (features/calls/) and list the handlers below. See README "Adding a handler".
 */
object CallsFeature : Feature {
    override val name = "Calls & SMS"
    override fun handlers(): List<CommandHandler> = listOf(
        // TODO: add handlers, e.g. DialHandler,
    )
}
