package app.voicepanel.features.whatsapp

import android.content.Intent
import android.net.Uri
import android.telephony.TelephonyManager
import app.voicepanel.accessibility.Selector
import app.voicepanel.accessibility.UiAutomator
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Opens a WhatsApp chat with a prefilled message (deep link), then presses Send through the
 * Accessibility Service: by view id first, then by the button's content description, then OCR.
 */
object WhatsAppSender {
    const val WHATSAPP = "com.whatsapp"
    const val BUSINESS = "com.whatsapp.w4b"

    /** Optional prefs: preferred package and a calling-code override (e.g. "91"). */
    const val PREF_PACKAGE = "whatsapp.package"
    const val PREF_CALLING_CODE = "whatsapp.calling_code"

    /** Content descriptions of the Send button in a few phone languages. */
    private val SEND_LABELS = listOf("Send", "भेजें", "Enviar", "Envoyer", "Senden", "Invia", "إرسال", "Kirim", "পাঠান")

    /** Dialog WhatsApp shows when the number has no account. */
    private val NOT_ON_WHATSAPP = listOf("isn't on WhatsApp", "isn’t on WhatsApp", "is not on WhatsApp", "not on WhatsApp")

    /** The app to use, or null with a reason when it isn't installed. */
    fun pickPackage(ctx: HandlerContext, business: Boolean): Pair<String?, String> {
        if (business) {
            return if (ctx.isInstalled(BUSINESS)) BUSINESS to "WhatsApp Business"
            else null to "WhatsApp Business isn't installed."
        }
        val preferred = ctx.prefs.getString(PREF_PACKAGE, null)
        val order = listOfNotNull(preferred, WHATSAPP, BUSINESS).distinct()
        val pkg = order.firstOrNull { ctx.isInstalled(it) }
            ?: return null to "WhatsApp isn't installed."
        return pkg to if (pkg == BUSINESS) "WhatsApp Business" else "WhatsApp"
    }

    /** Calling code to add to numbers saved without one: pref, then SIM/network country, then locale. */
    fun defaultCallingCode(ctx: HandlerContext): String {
        ctx.prefs.getString(PREF_CALLING_CODE, null)?.filter(Char::isDigit)?.takeIf { it.isNotEmpty() }?.let { return it }
        val tm = ctx.appContext.getSystemService(TelephonyManager::class.java)
        val isos = listOfNotNull(tm?.simCountryIso, tm?.networkCountryIso, Locale.getDefault().country)
        return isos.firstNotNullOfOrNull { WaNumbers.callingCode(it.ifBlank { null }) } ?: ""
    }

    /** Opens the chat with [number] (international digits) and optional prefilled [text]. */
    fun openChat(ctx: HandlerContext, pkg: String, number: String, text: String?): Boolean =
        ctx.launch(Intent(Intent.ACTION_VIEW, Uri.parse(WaNumbers.sendLink(number, text))).setPackage(pkg)) ||
            ctx.launch(Intent(Intent.ACTION_VIEW, Uri.parse(WaNumbers.schemeLink(number, text))).setPackage(pkg))

    /** Opens the chat with [message] prefilled and presses Send. [who] is the spoken contact name. */
    suspend fun send(ctx: HandlerContext, pkg: String, appName: String, number: String, who: String, message: String): CommandResult {
        val shown = "$appName → $who: $message"
        if (!openChat(ctx, pkg, number, message)) {
            return CommandResult.Failure("I couldn't open $appName.")
        }
        val ui = ctx.automator ?: return CommandResult.Success(
            "Your message to $who is ready in $appName. Screen control is off, so please tap Send.", shown
        )
        if (!ui.waitForPackage(pkg, timeoutMs = 8000)) {
            return CommandResult.Failure("$appName didn't open in time, so the message wasn't sent.", shown)
        }

        val sendSelectors = listOf(Selector(viewId = "$pkg:id/send")) +
            SEND_LABELS.map { Selector(desc = it, exact = true, packageName = pkg) }
        val notOnSelectors = NOT_ON_WHATSAPP.map { Selector(text = it, packageName = pkg) }
        val hit = ui.waitForAny(*(sendSelectors + notOnSelectors).toTypedArray(), timeoutMs = 8000)

        val pressed = when {
            hit == null -> pressSendByOcr(ui, message)
            hit.first >= sendSelectors.size -> {
                ui.click(Selector(text = "OK", exact = true, packageName = pkg), timeoutMs = 1500, useOcr = false)
                return CommandResult.Failure("$who doesn't seem to be on $appName.", shown)
            }
            else -> ui.click(hit.second)
        }
        if (!pressed) {
            return CommandResult.Failure("I opened the chat with $who but couldn't find the Send button. Please tap it.", shown)
        }
        return if (confirmSent(ui, pkg, message)) CommandResult.Success("Sent to $who on $appName.", shown)
        else CommandResult.Failure("I pressed Send, but the message to $who still looks unsent. Please check $appName.", shown)
    }

    /**
     * Last resort when the accessibility tree has no Send button. The button is an icon,
     * so OCR only helps where the label is drawn as text; labels that also occur in the
     * message are skipped so we never tap the typed text instead.
     */
    private suspend fun pressSendByOcr(ui: UiAutomator, message: String): Boolean {
        for (label in SEND_LABELS) {
            if (message.contains(label, ignoreCase = true)) continue
            if (ui.clickByOcr(label)) return true
        }
        return false
    }

    /** After pressing Send the input box empties. Unknown layouts (no input box found) count as sent. */
    private suspend fun confirmSent(ui: UiAutomator, pkg: String, message: String): Boolean {
        val probe = message.trim().take(12).lowercase(Locale.ROOT)
        val entry = Selector(viewId = "$pkg:id/entry")
        repeat(15) {
            val box = ui.find(entry) ?: return true
            val text = box.text?.toString()?.lowercase(Locale.ROOT).orEmpty()
            if (probe.isEmpty() || !text.contains(probe)) return true
            delay(200)
        }
        return false
    }
}
