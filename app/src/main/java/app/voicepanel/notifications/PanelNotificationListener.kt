package app.voicepanel.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

/**
 * Notification access. Bound by the system once the user grants "Notification access".
 * Keeps no copies: [snapshot] reads the live list on demand.
 * The Notifications feature builds reading/replying on top of this.
 */
class PanelNotificationListener : NotificationListenerService() {

    data class Item(
        val key: String,
        val packageName: String,
        val appName: String,
        val title: String,
        val text: String,
        val postTime: Long,
        val sbn: StatusBarNotification,
    ) {
        /** Inline-reply action (messaging apps), if any. */
        val replyAction: Notification.Action?
            get() = sbn.notification.actions?.firstOrNull { a -> a.remoteInputs?.isNotEmpty() == true }
    }

    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { if (instance === this) instance = null }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    /** Current notifications, newest first, without ongoing/system noise or our own. */
    fun snapshot(): List<Item> {
        val pm = packageManager
        return (activeNotifications ?: emptyArray())
            .filter { !it.isOngoing && it.packageName != packageName }
            .filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .map { sbn ->
                val ex = sbn.notification.extras
                val app = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
                } catch (e: Exception) { sbn.packageName }
                Item(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appName = app,
                    title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
                        ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty(),
                    postTime = sbn.postTime,
                    sbn = sbn,
                )
            }
            .sortedByDescending { it.postTime }
    }

    companion object {
        @Volatile var instance: PanelNotificationListener? = null
            private set

        fun isEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun component(context: Context) = ComponentName(context, PanelNotificationListener::class.java)
    }
}
