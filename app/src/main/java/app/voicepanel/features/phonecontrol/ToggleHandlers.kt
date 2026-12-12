package app.voicepanel.features.phonecontrol

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import app.voicepanel.accessibility.UiAutomator
import app.voicepanel.core.Command
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler
import kotlinx.coroutines.delay

/**
 * Wi-Fi, Bluetooth, mobile data, airplane mode, location, NFC.
 *
 * Android 10+ doesn't let apps flip these directly, so we open the system panel /
 * settings page (an intent) and, when screen control is on, press the switch by its
 * label. Without screen control the page stays open for the user to tap.
 */
object ConnectivityToggleHandler : CheckedTemplateHandler(
    "(turn|switch|put) {state} [the] {setting}",
    "(turn|switch|put) [the] {setting} {state}",
    "{state} [the] {setting}",
    "{setting} mode {state}",
    "{setting} {state}",
    "{setting} (on|off) (karo|kar do)",
    "(open|show) [the] {setting} (settings|panel|setting)",
) {
    override val id = "phonecontrol.toggle"
    override val examples = listOf("turn on wifi", "bluetooth off", "turn on airplane mode")

    enum class Setting(
        val spoken: String,
        val words: Set<String>,
        /** Compact (letters/digits only) switch labels, best first. */
        val labels: List<String>,
        val action: String,
    ) {
        WIFI("Wi-Fi", setOf("wifi", "wi fi", "wireless", "internet wifi", "wlan"),
            listOf("wifi", "usewifi", "wlan"), Settings.Panel.ACTION_WIFI),
        BLUETOOTH("Bluetooth", setOf("bluetooth", "bt"),
            listOf("bluetooth", "usebluetooth"), Settings.ACTION_BLUETOOTH_SETTINGS),
        DATA("Mobile data", setOf("mobile data", "data", "cellular data", "internet", "mobile internet", "net"),
            listOf("mobiledata", "cellulardata", "mobilenetwork", "data"), Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
        AIRPLANE("Airplane mode", setOf("airplane mode", "aeroplane mode", "flight mode", "airplane", "aeroplane", "flight"),
            listOf("airplanemode", "aeroplanemode", "flightmode"), Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        LOCATION("Location", setOf("location", "gps", "location services"),
            listOf("uselocation", "location", "accesstomylocation"), Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        NFC("NFC", setOf("nfc"), listOf("nfc", "usenfc"), Settings.ACTION_NFC_SETTINGS);

        companion object {
            fun from(s: String): Setting? = values().firstOrNull { s.trim() in it.words }
        }
    }

    override fun accept(slots: Map<String, String>) =
        Setting.from(slots["setting"] ?: "") != null && stateOk(slots)

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val setting = Setting.from(match["setting"]!!)!!
        val want: Boolean? = match["state"]?.let { PhoneParsing.onOff(it) }
            ?: when {
                Regex("\\bon (karo|kar do)\\b").containsMatchIn(command.text) -> true
                Regex("\\boff (karo|kar do)\\b").containsMatchIn(command.text) -> false
                else -> null
            }

        val now = currentState(setting, ctx)
        if (want != null && now == want) {
            return CommandResult.Success("${setting.spoken} is already ${if (want) "on" else "off"}.")
        }
        if (want != null && setting == Setting.BLUETOOTH && directBluetooth(ctx, want)) {
            return CommandResult.Success("Bluetooth ${if (want) "on" else "off"}.")
        }

        if (!ctx.launch(Intent(setting.action))) {
            if (!ctx.launch(Intent(Settings.ACTION_WIRELESS_SETTINGS)))
                return CommandResult.Failure("I couldn't open ${setting.spoken} settings.")
        }
        if (want == null) return CommandResult.Success("Here are the ${setting.spoken} settings.")

        val automator = ctx.automator ?: return CommandResult.Success(
            "I opened ${setting.spoken}. Tap the switch. Turn on screen control so I can do it for you."
        )
        val node = waitForToggle(automator, setting.labels)
            ?: return CommandResult.Success("I opened ${setting.spoken}, but couldn't find the switch. Please tap it.")
        if (node.isChecked != want) {
            if (!automator.click(node)) {
                return CommandResult.Failure("I couldn't press the ${setting.spoken} switch. Please tap it.")
            }
            // Wait for the switch to flip (or the system state to change).
            val end = System.currentTimeMillis() + 3000
            while (System.currentTimeMillis() < end) {
                node.refresh()
                if (node.isChecked == want || currentState(setting, ctx) == want) break
                delay(200)
            }
        }
        delay(300)
        automator.back() // close the panel / settings page, back to Voice Panel
        val ok = currentState(setting, ctx)?.let { it == want } ?: true
        return if (ok) CommandResult.Success("${setting.spoken} ${if (want) "on" else "off"}.")
        else CommandResult.Failure("${setting.spoken} didn't change. Please check the settings page.")
    }

    /** Current state when the system lets us read it, else null. */
    private fun currentState(setting: Setting, ctx: HandlerContext): Boolean? = try {
        val c = ctx.appContext
        when (setting) {
            Setting.WIFI -> (c.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled
            Setting.BLUETOOTH -> (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled
            Setting.AIRPLANE -> Settings.Global.getInt(c.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
            Setting.LOCATION -> (c.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isLocationEnabled
            Setting.DATA, Setting.NFC -> null
        }
    } catch (e: Exception) {
        null
    }

    /** Android 10-12 still allow turning Bluetooth on/off directly. */
    @Suppress("DEPRECATION", "MissingPermission")
    private fun directBluetooth(ctx: HandlerContext, on: Boolean): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !ctx.hasPermission(android.Manifest.permission.BLUETOOTH_CONNECT)) return false
        return try {
            val adapter = (ctx.appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
                ?: return false
            if (on) adapter.enable() else adapter.disable()
        } catch (e: SecurityException) {
            false
        }
    }

    private suspend fun waitForToggle(a: UiAutomator, labels: List<String>): AccessibilityNodeInfo? {
        val end = System.currentTimeMillis() + 5000
        while (true) {
            findToggle(a, labels)?.let { return it }
            if (System.currentTimeMillis() >= end) return null
            delay(250)
        }
    }

    /**
     * The checkable node whose row is labelled with one of [labels]. A row's label is
     * the text of the switch and of its ancestors, climbing only while the ancestor
     * holds a single switch (so we never read a neighbouring row's title).
     */
    fun findToggle(a: UiAutomator, labels: List<String>): AccessibilityNodeInfo? {
        val switches = mutableListOf<AccessibilityNodeInfo>()
        for (root in a.roots()) a.traverse(root) { n -> if (n.isCheckable) switches += n; switches.size < 40 }
        if (switches.isEmpty()) return null
        var best: AccessibilityNodeInfo? = null
        var bestScore = 0
        for (sw in switches) {
            val texts = rowTexts(a, sw)
            for ((i, label) in labels.withIndex()) {
                val score = when {
                    texts.any { it == label } -> 100 - i
                    texts.any { it.startsWith(label) } -> 50 - i
                    else -> 0
                }
                if (score > bestScore) { bestScore = score; best = sw }
            }
        }
        // A settings page with a single main switch (e.g. Bluetooth) whose label we don't know.
        return best ?: switches.singleOrNull()
    }

    private fun rowTexts(a: UiAutomator, sw: AccessibilityNodeInfo): List<String> {
        val out = mutableListOf<String>()
        fun add(n: AccessibilityNodeInfo) {
            n.text?.let { out += compact(it.toString()) }
            n.contentDescription?.let { out += compact(it.toString()) }
        }
        add(sw)
        var p = sw.parent
        var depth = 0
        while (p != null && depth < 3) {
            var checkables = 0
            val texts = mutableListOf<String>()
            a.traverse(p, maxNodes = 60) { n ->
                if (n.isCheckable) checkables++
                n.text?.let { texts += compact(it.toString()) }
                n.contentDescription?.let { texts += compact(it.toString()) }
                checkables <= 1
            }
            if (checkables > 1) break
            out += texts
            p = p.parent
            depth++
        }
        return out.filter { it.isNotEmpty() }
    }

    /** "Wi‑Fi" (with a non-breaking hyphen) -> "wifi". */
    fun compact(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }
}
