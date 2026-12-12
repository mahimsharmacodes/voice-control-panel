package app.voicepanel.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Reusable screen-automation helpers for handlers. Get it via `ctx.requireAutomator()`.
 *
 * Rules of thumb (keep automations robust across phones, languages and app updates):
 *  - Prefer an Intent / deep link. Use these helpers only for the last step(s).
 *  - Find nodes by text / content description / view id, never by screen position.
 *  - Pass several label variants: `clickAny("Send", "भेजें")`.
 *  - Always `waitFor` the next screen instead of fixed sleeps.
 *  - Every action returns false on failure; turn that into a spoken failure.
 *
 * All functions are main-thread safe and suspend only while waiting.
 */
class UiAutomator(
    private val service: AccessibilityService,
    val ocr: ScreenOcr?,
) {
    // ---- reading the screen -------------------------------------------------------

    /** Roots of all interactive windows (active app first), falling back to the active window. */
    fun roots(): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        service.rootInActiveWindow?.let { list += it }
        try {
            for (w in service.windows) {
                val r = w.root ?: continue
                if (list.none { it == r }) list.add(r)
            }
        } catch (_: Exception) { /* windows may be unavailable briefly */ }
        return list
    }

    /** Package name of the app in the foreground, if known. */
    fun currentPackage(): String? =
        service.rootInActiveWindow?.packageName?.toString()
            ?: (service as? ControlAccessibilityService)?.lastPackage

    /** First node matching [selector] (breadth-first, capped for speed), or null. */
    fun find(selector: Selector): AccessibilityNodeInfo? = findAll(selector, limit = 1).firstOrNull()

    fun findAll(selector: Selector, limit: Int = 50): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        for (root in roots()) {
            traverse(root) { n ->
                if (selector.matches(n)) out += n
                out.size < limit
            }
            if (out.size >= limit) break
        }
        return out
    }

    /** All visible text on screen, top to bottom (handy for reading content aloud or debugging). */
    fun screenText(): List<String> {
        val out = mutableListOf<String>()
        for (root in roots()) traverse(root) { n ->
            val label = n.text?.toString()?.takeIf { it.isNotBlank() }
                ?: n.contentDescription?.toString()?.takeIf { it.isNotBlank() }
            if (label != null) out.add(label)
            true
        }
        return out
    }

    /** BFS; [visit] returns false to stop. Caps node count so huge lists can't freeze a slow phone. */
    fun traverse(root: AccessibilityNodeInfo, maxNodes: Int = 3000, visit: (AccessibilityNodeInfo) -> Boolean) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var seen = 0
        while (queue.isNotEmpty() && seen < maxNodes) {
            val n = queue.removeFirst()
            seen++
            if (!visit(n)) return
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.addLast(it) }
        }
    }

    // ---- waiting ------------------------------------------------------------------

    /** Wait until [selector] appears. Returns the node or null on timeout. */
    suspend fun waitFor(selector: Selector, timeoutMs: Long = 5000, pollMs: Long = 200): AccessibilityNodeInfo? {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            find(selector)?.let { return it }
            if (System.currentTimeMillis() >= end) return null
            delay(pollMs)
        }
    }

    /** Wait until any of [selectors] appears; returns (index, node) or null. */
    suspend fun waitForAny(vararg selectors: Selector, timeoutMs: Long = 5000): Pair<Int, AccessibilityNodeInfo>? {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            selectors.forEachIndexed { i, s -> find(s)?.let { return i to it } }
            if (System.currentTimeMillis() >= end) return null
            delay(200)
        }
    }

    /** Wait until [packageName] is in the foreground. */
    suspend fun waitForPackage(packageName: String, timeoutMs: Long = 6000): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (currentPackage() == packageName) return true
            delay(200)
        }
        return currentPackage() == packageName
    }

    // ---- acting -------------------------------------------------------------------

    /** Click [node] or its nearest clickable ancestor; falls back to a tap gesture at its center. */
    suspend fun click(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        var depth = 0
        while (n != null && depth < 8) {
            if (n.isClickable && n.isEnabled && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            n = n.parent
            depth++
        }
        val r = Rect().also { node.getBoundsInScreen(it) }
        return !r.isEmpty && tap(r.exactCenterX(), r.exactCenterY())
    }

    /**
     * Find and click. Tries the accessibility tree first (waiting up to [timeoutMs]),
     * then OCR on a screenshot as a last resort (Android 11+).
     */
    suspend fun click(selector: Selector, timeoutMs: Long = 4000, useOcr: Boolean = true): Boolean {
        waitFor(selector, timeoutMs)?.let { return click(it) }
        if (useOcr) for (label in selector.ocrLabels()) if (clickByOcr(label)) return true
        return false
    }

    /** Click the first element whose text or description contains any of [labels]. */
    suspend fun clickAny(vararg labels: String, timeoutMs: Long = 4000, useOcr: Boolean = true): Boolean =
        click(Selector(anyText = labels.toList()), timeoutMs, useOcr)

    /** OCR fallback only: screenshot, find [label], tap its center. */
    suspend fun clickByOcr(label: String): Boolean {
        val o = ocr ?: return false
        if (!o.isSupported) return false
        val r = o.findText(label) ?: return false
        return tap(r.exactCenterX(), r.exactCenterY())
    }

    suspend fun longPress(node: AccessibilityNodeInfo): Boolean {
        if (node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
        val r = Rect().also { node.getBoundsInScreen(it) }
        return gesture(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY(), 700)
    }

    /** Type [text] into [node] (replaces its content). Falls back to paste via clipboard. */
    suspend fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return true
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("voicepanel", text))
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        delay(100)
        return node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    /** Type into the field matching [selector], or the focused/first editable field if null. */
    suspend fun type(text: String, selector: Selector? = null, timeoutMs: Long = 4000): Boolean {
        val node = if (selector != null) waitFor(selector, timeoutMs)
        else focusedEditable() ?: waitFor(Selector(editableOnly = true), timeoutMs)
        return node != null && setText(node, text)
    }

    fun focusedEditable(): AccessibilityNodeInfo? =
        roots().firstNotNullOfOrNull { it.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
            ?.takeIf { it.isEditable }

    /** Scroll the first scrollable container (or [node]) forward/backward. */
    fun scroll(forward: Boolean = true, node: AccessibilityNodeInfo? = null): Boolean {
        val target = node ?: roots().firstNotNullOfOrNull { r ->
            var found: AccessibilityNodeInfo? = null
            traverse(r) { n -> if (n.isScrollable) { found = n; false } else true }
            found
        } ?: return false
        return target.performAction(
            if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        )
    }

    /** Scroll until [selector] is visible (or [maxScrolls] reached). */
    suspend fun scrollTo(selector: Selector, maxScrolls: Int = 10): AccessibilityNodeInfo? {
        repeat(maxScrolls) {
            find(selector)?.let { return it }
            if (!scroll(true)) return null
            delay(300)
        }
        return find(selector)
    }

    // ---- gestures -----------------------------------------------------------------

    suspend fun tap(x: Float, y: Float): Boolean = gesture(x, y, x, y, 50)

    suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 300): Boolean =
        gesture(x1, y1, x2, y2, durationMs)

    private suspend fun gesture(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        return suspendCancellableCoroutine { cont ->
            val ok = service.dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }
                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            }, null)
            if (!ok && cont.isActive) cont.resume(false)
        }
    }

    // ---- global actions -----------------------------------------------------------

    fun back() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    fun home() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
    fun recents() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
    fun openNotifications() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
    fun openQuickSettings() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
    fun powerDialog() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
    fun lockScreen() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
    fun screenshot() = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)

    /** Dismiss the notification shade / quick settings (Android 12+), else presses back. */
    fun closeShade(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        else back()
}
