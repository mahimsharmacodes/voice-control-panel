package app.voicepanel.features.media

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.Templates

/**
 * Media buttons sent to whatever is playing (YouTube, Spotify, the music app...), the same as
 * a headset button. No permission or screen control needed.
 */
object MediaKeys {
    enum class Action(val keyCode: Int, val spoken: String) {
        PLAY(KeyEvent.KEYCODE_MEDIA_PLAY, "Playing."),
        PAUSE(KeyEvent.KEYCODE_MEDIA_PAUSE, "Paused."),
        TOGGLE(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Okay."),
        STOP(KeyEvent.KEYCODE_MEDIA_STOP, "Stopped."),
        NEXT(KeyEvent.KEYCODE_MEDIA_NEXT, "Next."),
        PREVIOUS(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous."),
    }

    fun send(ctx: HandlerContext, action: Action): CommandResult {
        val audio = ctx.appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, action.keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, action.keyCode, 0))
        return CommandResult.Success(action.spoken)
    }
}

/** play / pause / resume / stop / next / previous for the current media. */
object MediaControlHandler : CommandHandler {
    private const val THING = "[the] [(music|song|songs|track|video|media|playback|audio|gaana|gana|it|this)]"

    private val byAction: List<Pair<MediaKeys.Action, Templates>> = listOf(
        MediaKeys.Action.TOGGLE to Templates(
            "play (pause|or pause)",
            "(toggle|play pause) $THING",
        ),
        MediaKeys.Action.PAUSE to Templates(
            "(pause|hold) $THING",
            "stop (the|this) (music|song|track|video|media|playback|audio)",
            "stop (music|song|playing|video|playback|audio)",
            "(music|song|gaana|gana|video) (band|ruko|rok|rok do|band karo|pause karo|stop karo)",
            "(pause karo|pause kar do|rok do|ruko)",
        ),
        MediaKeys.Action.PLAY to Templates(
            "(play|resume|continue|unpause|start) $THING",
            "(play|resume|continue|start) (the|my) (music|song|video)",
            "(play|resume) (music|song|songs|video)",
            "(music|song|gaana|gana|gaane|video) (chalao|bajao|chalu karo|play karo|shuru karo|chala do)",
            "(play karo|chalu karo|resume karo)",
        ),
        MediaKeys.Action.NEXT to Templates(
            "(next|skip) $THING",
            "(play|go to) [the] next (song|track|video)",
            "skip (this|the) (one|song|track|video)",
            "(agla|agli|next) (gaana|gana|song|video) [(chalao|lagao|bajao)]",
        ),
        MediaKeys.Action.PREVIOUS to Templates(
            "(previous|prev|last|back) (song|track|video)",
            "previous",
            "(play|go to|go back to) [the] (previous|last) (song|track|video|one)",
            "(pichla|pichhla|pichli) (gaana|gana|song|video) [(chalao|lagao|bajao)]",
        ),
    )

    override val id = "media.control"
    override val examples = listOf("pause the music", "next song", "previous song")

    override fun match(command: Command): Match? {
        for ((action, t) in byAction) if (t.match(command.text) != null) return Match(1.0, mapOf("action" to action.name))
        return null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        MediaKeys.send(ctx, MediaKeys.Action.valueOf(match["action"]!!))
}
