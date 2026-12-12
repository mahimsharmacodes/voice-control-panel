package app.voicepanel.features.notifications

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * Notifications: read new notifications aloud, reply to messaging notifications (RemoteInput), dismiss. Uses PanelNotificationListener.
 *
 * Owned by the "Notifications" work. Put every handler and helper for this feature in this
 * folder (features/notifications/) and list the handlers below. See README "Adding a handler".
 */
object NotificationsFeature : Feature {
    override val name = "Notifications"
    override fun handlers(): List<CommandHandler> = listOf(
        // TODO: add handlers, e.g. DialHandler,
    )
}
