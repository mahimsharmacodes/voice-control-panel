package app.voicepanel.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * The app's Accessibility Service. It does no work on its own: it only exposes
 * [automator] so handlers can read and drive the screen when a command needs it.
 * Event handling is kept to a timestamp update so it costs almost nothing on low-end phones.
 */
class ControlAccessibilityService : AccessibilityService() {

    lateinit var automator: UiAutomator
        private set

    /** Package of the window that last changed (cheap foreground-app hint). */
    @Volatile var lastPackage: String? = null
        private set

    /** Bumped on every window change; [UiAutomator.waitFor] uses it to poll sooner. */
    @Volatile var lastEventAt: Long = 0L
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        automator = UiAutomator(this, MlKitScreenOcr(this))
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        lastEventAt = System.currentTimeMillis()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()?.let { lastPackage = it }
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        /** The running service, or null if it is not enabled. */
        @Volatile var instance: ControlAccessibilityService? = null
            private set

        /** True if the user switched the service on in Settings (it may still be connecting). */
        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, ControlAccessibilityService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any { it.equals(me, ignoreCase = true) }
        }
    }
}
