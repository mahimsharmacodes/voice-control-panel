package app.voicepanel.features.notifications

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * Notifications: read notifications aloud, reply to messaging notifications through their
 * inline reply (RemoteInput) action, and clear them. Reads PanelNotificationListener's live
 * list only while a command runs; nothing in the background.
 *
 * - [Notes]: pure logic (titles, summary, name/message split), unit-tested.
 * - [NotificationSource]: Android side (listener access, sending replies, dismissing).
 * - NotificationHandlers.kt: the voice commands.
 */
object NotificationsFeature : Feature {
    override val name = "Notifications"
    override fun handlers(): List<CommandHandler> = listOf(
        ReadNotificationsHandler,
        ReplyHandler,
        ClearNotificationsHandler,
    )
}
