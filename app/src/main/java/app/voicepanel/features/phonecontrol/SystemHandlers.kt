package app.voicepanel.features.phonecontrol

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import app.voicepanel.core.Command
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.HandlerException
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler

/** "turn on the flashlight", "torch off", "torch jalao". No permission needed. */
object FlashlightHandler : CheckedTemplateHandler(
    "(turn|switch|put) {state} [the] (flashlight|torch|flash)",
    "(turn|switch|put) [the] (flashlight|torch|flash) {state}",
    "(flashlight|torch|flash) {state}",
    "{state} [the] (flashlight|torch|flash)",
    "(toggle) [the] (flashlight|torch|flash)",
    "(flashlight|torch|flash)",
    "(flashlight|torch) {state}",
) {
    override val id = "phonecontrol.flashlight"
    override val examples = listOf("turn on the flashlight", "torch off")

    /** Last state we set (the system doesn't offer a synchronous getter). */
    @Volatile private var on = false

    override fun accept(slots: Map<String, String>) = stateOk(slots)

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val want = match["state"]?.let { PhoneParsing.onOff(it) } ?: !on
        val cm = ctx.appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return CommandResult.Failure("This phone has no flashlight.")
        return try {
            cm.setTorchMode(id, want)
            on = want
            CommandResult.Success(if (want) "Flashlight on." else "Flashlight off.")
        } catch (e: Exception) {
            CommandResult.Failure("I couldn't use the flashlight. The camera may be busy.")
        }
    }
}

/**
 * Ringer / alarm / notification / call volume. Media volume ("volume up", "mute") is
 * owned by the media feature, so every template here names the stream.
 */
object StreamVolumeHandler : CheckedTemplateHandler(
    "(increase|raise|turn up) [the] {stream} volume",
    "(decrease|lower|reduce|turn down) [the] {stream} volume",
    "{stream} volume (up|down|max|min|full|zero)",
    "(set|change|make) [the] {stream} volume to {level}",
    "{stream} volume {level}",
    "(mute|unmute) [the] {stream} [(volume|sound)]",
) {
    override val id = "phonecontrol.stream_volume"
    override val examples = listOf("ringer volume up", "set alarm volume to 80 percent")

    private val STREAMS = mapOf(
        "ringer" to AudioManager.STREAM_RING, "ring" to AudioManager.STREAM_RING,
        "ringtone" to AudioManager.STREAM_RING, "phone" to AudioManager.STREAM_RING,
        "alarm" to AudioManager.STREAM_ALARM, "alarms" to AudioManager.STREAM_ALARM,
        "notification" to AudioManager.STREAM_NOTIFICATION, "notifications" to AudioManager.STREAM_NOTIFICATION,
        "call" to AudioManager.STREAM_VOICE_CALL, "in call" to AudioManager.STREAM_VOICE_CALL,
        "voice call" to AudioManager.STREAM_VOICE_CALL, "earpiece" to AudioManager.STREAM_VOICE_CALL,
    )

    override fun accept(slots: Map<String, String>) = slots["stream"] in STREAMS

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val name = match["stream"]!!
        val stream = STREAMS.getValue(name)
        val am = ctx.appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(stream)
        val min = am.getStreamMinVolume(stream)
        val t = command.text
        val target: Int? = when {
            match["level"] != null -> PhoneParsing.parseLevel(match["level"]!!, max)
                ?.let { PhoneParsing.scale(it, min, max) }
                ?: return CommandResult.Failure("What level? Say a number of percent.")
            Regex("\\b(max|full)\\b").containsMatchIn(t) -> max
            Regex("\\b(min|zero)\\b").containsMatchIn(t) -> min
            else -> null
        }
        try {
            when {
                t.startsWith("unmute") -> am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                t.startsWith("mute") -> am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                target != null -> am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
                Regex("\\b(decrease|lower|reduce|down)\\b").containsMatchIn(t) ->
                    repeat(2) { am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, if (it == 0) AudioManager.FLAG_SHOW_UI else 0) }
                else ->
                    repeat(2) { am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, if (it == 0) AudioManager.FLAG_SHOW_UI else 0) }
            }
        } catch (e: SecurityException) {
            // Changing ring/notification volume to 0 counts as Do Not Disturb on some phones.
            throw HandlerException("Android needs Do Not Disturb access for that. " + openDndAccess(ctx))
        }
        val pct = (am.getStreamVolume(stream) * 100 + max / 2) / max.coerceAtLeast(1)
        return CommandResult.Success("${name.replaceFirstChar { it.uppercase() }} volume is at $pct percent.")
    }
}

/** Opens the Do Not Disturb access page; returns the spoken hint. */
internal fun openDndAccess(ctx: HandlerContext): String {
    ctx.launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    return "I opened the settings page: allow Voice Panel, then say it again."
}

/** Silent / vibrate / normal ringer, and Do Not Disturb. */
object RingerModeHandler : CheckedTemplateHandler(
    // silent
    "[(put|set|turn|switch)] [the] (phone|ringer|mobile) (on|to) silent [mode]",
    "(turn|switch|put) {state} silent mode",
    "(turn|switch|put) silent mode {state}",
    "silent mode [{state}]",
    "(silent|mute phone|mute the phone|mute ringer)",
    "(phone|mobile) silent (karo|kar do|par daalo)",
    "silent (karo|kar do)",
    // vibrate
    "[(put|set|turn|switch)] [the] (phone|ringer|mobile) (on|to) (vibrate|vibration) [mode]",
    "(turn|switch|put) {state} (vibrate|vibration) mode",
    "(vibrate|vibration) mode [{state}]",
    "vibrate (karo|kar do|par daalo)",
    // normal
    "[(put|set|turn|switch)] [the] (phone|ringer|mobile) (on|to|back to) (normal|ring|ringing|sound|general) [mode]",
    "(normal|ring|ringing|sound|general) mode [on]",
    "(turn|switch) off (silent|vibrate|vibration)",
    "(unmute|unsilence) [the] (phone|ringer)",
    "(silent|vibrate) (hatao|band karo)",
    // DND
    "(turn|switch|put) {state} (do not disturb|dnd|focus mode)",
    "(do not disturb|dnd) [mode] [{state}]",
) {
    override val id = "phonecontrol.ringer_mode"
    override val examples = listOf("silent mode", "vibrate mode", "turn off do not disturb")

    override fun accept(slots: Map<String, String>) = stateOk(slots)

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val t = command.text
        val state = match["state"]?.let { PhoneParsing.onOff(it) }
        val off = state == false || Regex("\\b(turn off|switch off|hatao|band karo)\\b").containsMatchIn(t)
        val nm = ctx.appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = ctx.appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        if (Regex("\\b(do not disturb|dnd|focus mode)\\b").containsMatchIn(t)) {
            if (!nm.isNotificationPolicyAccessGranted) throw HandlerException("I need Do Not Disturb access. " + openDndAccess(ctx))
            nm.setInterruptionFilter(
                if (off) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY
            )
            return CommandResult.Success(if (off) "Do Not Disturb is off." else "Do Not Disturb is on.")
        }

        val mode = when {
            Regex("\\b(normal|ring|ringing|sound|general|unmute|unsilence)\\b").containsMatchIn(t) -> AudioManager.RINGER_MODE_NORMAL
            off -> AudioManager.RINGER_MODE_NORMAL
            Regex("\\b(vibrate|vibration)\\b").containsMatchIn(t) -> AudioManager.RINGER_MODE_VIBRATE
            else -> AudioManager.RINGER_MODE_SILENT
        }
        try {
            am.ringerMode = mode
        } catch (e: SecurityException) {
            throw HandlerException("I need Do Not Disturb access to change that. " + openDndAccess(ctx))
        }
        // Some phones silently refuse SILENT without DND access; check.
        if (am.ringerMode != mode && !nm.isNotificationPolicyAccessGranted) {
            throw HandlerException("I need Do Not Disturb access to change that. " + openDndAccess(ctx))
        }
        return CommandResult.Success(
            when (mode) {
                AudioManager.RINGER_MODE_SILENT -> "Phone is on silent."
                AudioManager.RINGER_MODE_VIBRATE -> "Phone is on vibrate."
                else -> "Ringer is back on."
            }
        )
    }
}

/** "battery level", "how much battery is left", "battery kitni hai". */
object BatteryHandler : TemplateHandler(
    "[what is] [(my|the)] battery [(level|percentage|percent|status|charge)]",
    "how much (battery|charge) [is] [(left|remaining|do i have|is there)]",
    "(is) [the] phone charging",
    "(check|tell me|say) [(my|the)] battery [(level|percentage)]",
    "battery (kitni|kitna|kitne) [(hai|bachi hai|percent hai)]",
    "kitni battery [(hai|bachi hai)]",
) {
    override val id = "phonecontrol.battery"
    override val examples = listOf("battery level")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val bm = ctx.appContext.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        var level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val sticky = ctx.appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (level !in 0..100 && sticky != null) {
            val l = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val s = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (l >= 0 && s > 0) level = l * 100 / s
        }
        if (level !in 0..100) return CommandResult.Failure("I couldn't read the battery level.")
        val plugged = (sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val charging = bm.isCharging || plugged
        return CommandResult.Success(
            "Battery is at $level percent" + when {
                level >= 100 && plugged -> ", fully charged."
                charging -> " and charging."
                else -> "."
            }
        )
    }
}

/** "brightness 50 percent", "increase brightness", "max brightness". Needs "Modify system settings". */
object BrightnessHandler : CheckedTemplateHandler(
    "(set|change|make|put) [the] [screen] brightness [to] {level}",
    "[screen] brightness {level}",
    "(increase|raise|turn up) [the] [screen] brightness",
    "(decrease|lower|reduce|turn down|dim) [the] [screen] brightness",
    "[screen] brightness (up|down|kam karo|badhao|zyada karo)",
    "(max|maximum|full|min|minimum|lowest|highest) brightness",
    "(auto|automatic|adaptive) brightness [{state}]",
    "(turn|switch) {state} (auto|automatic|adaptive) brightness",
    "(dim|brighten) [the] screen",
) {
    override val id = "phonecontrol.brightness"
    override val examples = listOf("brightness 30 percent", "increase brightness")

    override fun accept(slots: Map<String, String>) =
        stateOk(slots) && slots["level"]?.let { PhoneParsing.parseLevel(it) != null } ?: true

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val c = ctx.appContext
        if (!Settings.System.canWrite(c)) {
            ctx.launch(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + c.packageName)))
            return CommandResult.Failure("I need the Modify system settings permission. Turn it on, then say it again.")
        }
        val cr = c.contentResolver
        val t = command.text
        if (Regex("\\b(auto|automatic|adaptive)\\b").containsMatchIn(t)) {
            val on = match["state"]?.let { PhoneParsing.onOff(it) } ?: true
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            return CommandResult.Success(if (on) "Auto brightness on." else "Auto brightness off.")
        }
        val current = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
        val currentPct = current * 100 / 255
        val pct = when {
            match["level"] != null -> PhoneParsing.parseLevel(match["level"]!!)
                ?: return CommandResult.Failure("What level? Say a number of percent.")
            Regex("\\b(max|maximum|full|highest)\\b").containsMatchIn(t) -> 100
            Regex("\\b(min|minimum|lowest)\\b").containsMatchIn(t) -> 0
            Regex("\\b(decrease|lower|reduce|down|dim|kam)\\b").containsMatchIn(t) -> currentPct - 20
            else -> currentPct + 20
        }.coerceIn(0, 100)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, PhoneParsing.scale(pct, 1, 255))
        return CommandResult.Success("Brightness at $pct percent.")
    }
}
