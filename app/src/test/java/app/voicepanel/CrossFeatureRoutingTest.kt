package app.voicepanel

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.TextNormalizer
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * With every feature registered together, each phrase must still reach the right feature.
 * Picks the winner the same way CommandRouter.choose does for a single alternative.
 */
class CrossFeatureRoutingTest {
    private val handlers = FeatureRegistry.allHandlers()

    private fun winner(phrase: String): CommandHandler? {
        val text = TextNormalizer.normalize(phrase)
        val cmd = Command(phrase, text, listOf(text))
        var best: CommandHandler? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (h in handlers) {
            val m = try { h.match(cmd) } catch (e: Exception) { null } ?: continue
            if (m.confidence > bestScore || (m.confidence == bestScore && h.priority > best!!.priority)) {
                best = h; bestScore = m.confidence
            }
        }
        return best
    }

    private fun feature(id: String) = id.substringBefore('.')

    @Test fun everyExampleReachesItsOwnFeature() {
        // Saved shortcuts load from prefs at app start, so their example can't match here.
        val wrong = handlers.filter { it.id != "phonecontrol.shortcut_run" }.flatMap { h ->
            h.examples.mapNotNull { ex ->
                val w = winner(ex)
                if (w == null || feature(w.id) != feature(h.id)) "'$ex' (${h.id}) -> ${w?.id}" else null
            }
        }
        assertTrue("Examples routed to the wrong feature:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun overlappingPhrasesGoToTheOwner() {
        val cases = mapOf(
            "volume up" to "media.volume",
            "mute" to "media.volume",
            "set volume to 50" to "media.volume",
            "ringer volume up" to "phonecontrol.stream_volume",
            "alarm volume 80 percent" to "phonecontrol.stream_volume",
            "send hi to rahul on whatsapp" to "whatsapp.send",
            "whatsapp mom I'm coming" to "whatsapp.send",
            "text mom I'm running late" to "calls.sms.send",
            "call mom" to "calls.dial",
            "open whatsapp" to "phonecontrol.open_app",
            "open youtube" to "phonecontrol.open_app",
            "play lofi on youtube" to "media.youtube.play",
            "search cooking videos on youtube" to "media.youtube.search",
            "search for weather tomorrow" to "phonecontrol.web_search",
            "set an alarm for 7 am" to "alarms.set",
            "set a timer for 5 minutes" to "alarms.timer",
            "stop the timer" to "alarms.stopTimer",
            "read my notifications" to "notifications.read",
            "read my whatsapp notifications" to "notifications.read",
            "read my last message" to "calls.sms.read",
            "reply to rahul I'm on my way" to "notifications.reply",
            "turn on wifi" to "phonecontrol.toggle",
            "turn off do not disturb" to "phonecontrol.ringer_mode",
            "pause the music" to "media.control",
            "next song" to "media.control",
            "hang up" to "calls.end",
            "what time is it" to "builtin.time",
            "set language to hindi" to "builtin.language",
            "hindi mein bolo" to "builtin.language",
            "offline recognition on" to "builtin.offline",
        )
        val wrong = cases.mapNotNull { (phrase, id) ->
            val w = winner(phrase)?.id
            if (w != id) "'$phrase' -> $w (expected $id)" else null
        }
        assertTrue("Phrases routed wrongly:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }
}
