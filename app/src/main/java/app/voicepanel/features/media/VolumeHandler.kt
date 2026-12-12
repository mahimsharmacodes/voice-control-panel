package app.voicepanel.features.media

import android.content.Context
import android.media.AudioManager
import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.Templates
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Media volume (music, videos, YouTube). Ringer/alarm volume belongs to phone controls.
 *
 *   volume up / louder / awaaz badhao / increase volume by 20 percent
 *   volume down / quieter / awaaz kam karo
 *   set volume to 50 / volume 7 (0-10 scale) / max volume / half volume
 *   mute / unmute / what's the volume
 */
object VolumeHandler : CommandHandler {
    enum class Op { UP, DOWN, SET, MUTE, UNMUTE, GET }

    private const val VOL = "[(media|music)] (volume|sound|awaaz|aawaz|awaz)"

    private val byOp: List<Pair<Op, Templates>> = listOf(
        Op.SET to Templates(
            "(set|change|put|make|turn|keep) [the] $VOL (to|at) {level}",
            "$VOL (to|at) {level}",
            "volume {level}",
            "{level} volume",
            "$VOL {level} (karo|kar do|par karo|pe karo|rakho)",
        ),
        Op.UP to Templates(
            "(increase|raise|turn up|boost|up) [the] $VOL [by {level}]",
            "$VOL (up|increase|louder|badhao|badha do|zyada karo|jyada karo|tez karo|tej karo|aur badhao) [by {level}]",
            "[(make it|a bit|a little)] louder",
            "(turn|make) it (up|louder)",
        ),
        Op.DOWN to Templates(
            "(decrease|lower|reduce|turn down|down) [the] $VOL [by {level}]",
            "$VOL (down|decrease|lower|quieter|kam karo|kam kar do|ghatao|ghata do|dheere karo|dhire karo|dheemi karo) [by {level}]",
            "[(make it|a bit|a little)] (quieter|softer)",
            "(turn|make) it (down|quieter|softer)",
        ),
        Op.MUTE to Templates(
            "mute [the] [(volume|sound|media|music|video|it|phone|audio)]",
            "$VOL (off|band karo|band kar do|mute karo)",
        ),
        Op.UNMUTE to Templates(
            "unmute [the] [(volume|sound|media|music|video|it|phone|audio)]",
            "$VOL (on|wapas karo|chalu karo|unmute karo)",
        ),
        Op.GET to Templates(
            "what is the $VOL [level]",
            "how loud is it",
            "$VOL kitna hai",
        ),
    )

    override val id = "media.volume"
    override val examples = listOf("volume up", "set volume to 50", "mute")

    override fun match(command: Command): Match? {
        for ((op, t) in byOp) {
            val slots = t.match(command.text) ?: continue
            val level = slots["level"]
            if (level != null && VolumeLevels.parsePercent(level) == null) continue
            return Match(1.0, slots + ("op" to op.name))
        }
        return null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val audio = ctx.appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audio.isVolumeFixed) return CommandResult.Failure("This phone doesn't let apps change the volume.")
        val stream = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(stream)
        val cur = audio.getStreamVolume(stream)
        val level = match["level"]?.let { VolumeLevels.parsePercent(it) }
        fun pct(index: Int) = (index * 100.0 / max).roundToInt()
        fun set(index: Int): CommandResult {
            val i = index.coerceIn(0, max)
            if (audio.isStreamMute(stream) && i > 0) {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
            }
            audio.setStreamVolume(stream, i, AudioManager.FLAG_SHOW_UI)
            return CommandResult.Success("Volume ${pct(i)} percent.")
        }
        // Default step ≈ 13% (2 of 15 steps on most phones): one voice command should be noticeable.
        val step = if (level != null) ceil(level * max / 100.0).toInt().coerceAtLeast(1)
        else ceil(max * 0.13).toInt().coerceAtLeast(1)

        return when (Op.valueOf(match["op"]!!)) {
            Op.SET -> set(((level ?: 50) * max / 100.0).roundToInt())
            Op.UP -> if (cur >= max && !audio.isStreamMute(stream)) CommandResult.Success("Volume is already at maximum.")
            else set(cur + step)
            Op.DOWN -> if (cur <= 0) CommandResult.Success("Volume is already at zero.") else set(cur - step)
            Op.MUTE -> {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                CommandResult.Success("Muted.")
            }
            Op.UNMUTE -> {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                if (audio.getStreamVolume(stream) == 0) set(ceil(max * 0.3).toInt())
                else CommandResult.Success("Unmuted. Volume ${pct(audio.getStreamVolume(stream))} percent.")
            }
            Op.GET -> CommandResult.Success(
                if (audio.isStreamMute(stream)) "Media volume is muted." else "Media volume is ${pct(cur)} percent.",
            )
        }
    }
}
