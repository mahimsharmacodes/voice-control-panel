package app.voicepanel.features.phonecontrol

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * Phone controls and apps: open any installed app by name, flashlight, wifi/bluetooth panels, brightness, volume, DND, lock screen, back/home.
 *
 * Owned by the "Phone controls & apps" work. Put every handler and helper for this feature in this
 * folder (features/phonecontrol/) and list the handlers below. See README "Adding a handler".
 */
object PhoneControlFeature : Feature {
    override val name = "Phone controls & apps"
    override fun handlers(): List<CommandHandler> = listOf(
        // TODO: add handlers, e.g. DialHandler,
    )
}
