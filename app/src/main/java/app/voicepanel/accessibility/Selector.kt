package app.voicepanel.accessibility

import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

/**
 * Describes a node to find. All set fields must match. Text and description
 * comparisons are case-insensitive; [exact] = false means "contains".
 *
 *   Selector(text = "Send")
 *   Selector(desc = "Voice call")
 *   Selector(viewId = "com.whatsapp:id/send")
 *   Selector(anyText = listOf("Send", "भेजें"))   // label fallbacks, any language
 */
data class Selector(
    val text: String? = null,
    val desc: String? = null,
    /** Matches text OR content description against any of these labels. */
    val anyText: List<String>? = null,
    val viewId: String? = null,
    val className: String? = null,
    val packageName: String? = null,
    val exact: Boolean = false,
    val clickableOnly: Boolean = false,
    val editableOnly: Boolean = false,
) {
    fun matches(n: AccessibilityNodeInfo): Boolean {
        if (viewId != null && n.viewIdResourceName != viewId) return false
        if (className != null && n.className?.toString() != className) return false
        if (packageName != null && n.packageName?.toString() != packageName) return false
        if (clickableOnly && !n.isClickable) return false
        if (editableOnly && !n.isEditable) return false
        val t = n.text?.toString()
        val d = n.contentDescription?.toString()
        if (text != null && !same(t, text)) return false
        if (desc != null && !same(d, desc)) return false
        if (anyText != null && anyText.none { same(t, it) || same(d, it) }) return false
        return true
    }

    private fun same(actual: String?, wanted: String): Boolean {
        actual ?: return false
        val a = actual.trim().lowercase(Locale.ROOT)
        val w = wanted.trim().lowercase(Locale.ROOT)
        return if (exact) a == w else a.contains(w)
    }

    /** The labels to try with OCR if nothing in the accessibility tree matches. */
    fun ocrLabels(): List<String> = listOfNotNull(text, desc) + anyText.orEmpty()

    companion object {
        fun text(t: String, exact: Boolean = false) = Selector(text = t, exact = exact)
        fun desc(d: String, exact: Boolean = false) = Selector(desc = d, exact = exact)
        fun label(vararg labels: String) = Selector(anyText = labels.toList())
        fun id(viewId: String) = Selector(viewId = viewId)
    }
}
