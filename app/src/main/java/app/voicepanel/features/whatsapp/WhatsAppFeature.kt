package app.voicepanel.features.whatsapp

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * WhatsApp: open a chat, send a message, start voice/video calls (deep links first, accessibility taps by label as fallback).
 *
 * Owned by the "WhatsApp" work. Put every handler and helper for this feature in this
 * folder (features/whatsapp/) and list the handlers below. See README "Adding a handler".
 */
object WhatsAppFeature : Feature {
    override val name = "WhatsApp"
    override fun handlers(): List<CommandHandler> = listOf(
        // TODO: add handlers, e.g. DialHandler,
    )
}
