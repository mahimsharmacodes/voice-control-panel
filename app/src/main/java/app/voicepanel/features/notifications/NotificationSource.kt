package app.voicepanel.features.notifications

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationCompat
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.HandlerException
import app.voicepanel.notifications.PanelNotificationListener

/**
 * Android side of the feature: reads the live list from [PanelNotificationListener]
 * on demand (nothing is cached or polled) and sends inline replies.
 */
internal object NotificationSource {

    /** The connected listener, or a spoken failure explaining how to turn access on. */
    fun requireListener(ctx: HandlerContext): PanelNotificationListener {
        PanelNotificationListener.instance?.let { return it }
        if (!PanelNotificationListener.isEnabled(ctx.appContext)) throw HandlerException(
            "Notification access is off. Open setup from the main screen and allow notification access for Voice Panel."
        )
        // Enabled but not bound yet (e.g. after an update): ask the system to bind it.
        try {
            NotificationListenerService.requestRebind(PanelNotificationListener.component(ctx.appContext))
        } catch (e: Exception) {
        }
        throw HandlerException("Notification access is still connecting. Please try again in a moment.")
    }

    /** Current notifications as [Note]s, newest first, with the items for replying. */
    fun read(ctx: HandlerContext): List<Pair<Note, PanelNotificationListener.Item>> =
        requireListener(ctx).snapshot().map { toNote(it) to it }.filter { (n, _) ->
            n.title.isNotBlank() || n.text.isNotBlank()
        }

    private fun toNote(item: PanelNotificationListener.Item): Note {
        val n = item.sbn.notification
        var title = item.title
        var text = item.text
        // Chat apps: use the conversation name and the latest message.
        try {
            val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
            if (style != null) {
                style.conversationTitle?.toString()?.takeIf { it.isNotBlank() }?.let { conv ->
                    val sender = style.messages.lastOrNull()?.person?.name?.toString()
                    title = if (sender.isNullOrBlank() || sender == conv) conv else "$conv: $sender"
                }
                style.messages.lastOrNull()?.text?.toString()?.takeIf { it.isNotBlank() }?.let { text = it }
            }
        } catch (e: Exception) {
        }
        if (text.isBlank()) {
            text = n.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.lastOrNull()?.toString().orEmpty()
        }
        return Note(
            key = item.key,
            app = item.appName,
            title = title,
            text = text,
            postTime = item.postTime,
            canReply = item.replyAction != null,
            packageName = item.packageName,
        )
    }

    /** Fill the notification's RemoteInput with [message] and fire its reply action. */
    fun reply(ctx: HandlerContext, item: PanelNotificationListener.Item, message: String): Boolean {
        val action = item.replyAction ?: return false
        val inputs = action.remoteInputs?.filter { it.allowFreeFormInput } ?: return false
        if (inputs.isEmpty()) return false
        val intent = Intent()
        val results = Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, message) } }
        RemoteInput.addResultsToIntent(inputs.toTypedArray(), intent, results)
        return try {
            action.actionIntent.send(ctx.appContext, 0, intent)
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        }
    }

    fun dismissAll(ctx: HandlerContext) = requireListener(ctx).cancelAllNotifications()

    fun dismiss(ctx: HandlerContext, keys: List<String>) {
        val l = requireListener(ctx)
        keys.forEach { l.cancelNotification(it) }
    }
}
