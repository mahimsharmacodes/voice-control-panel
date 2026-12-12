package app.voicepanel.features.media

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Match
import app.voicepanel.core.TextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which media handler wins for a phrase, using the router's rule (confidence, then priority). */
class MediaTemplatesTest {
    private fun cmd(s: String) = Command(s, TextNormalizer.normalize(s))

    private fun best(s: String): Pair<CommandHandler, Match>? {
        val c = cmd(s)
        var best: Pair<CommandHandler, Match>? = null
        for (h in MediaFeature.handlers()) {
            val m = h.match(c) ?: continue
            val b = best
            if (b == null || m.confidence > b.second.confidence ||
                (m.confidence == b.second.confidence && h.priority > b.first.priority)
            ) best = h to m
        }
        return best
    }

    private fun assertRoutes(phrase: String, handler: CommandHandler, vararg slots: Pair<String, String>) {
        val b = best(phrase) ?: throw AssertionError("nothing matched '$phrase'")
        assertEquals("handler for '$phrase'", handler.id, b.first.id)
        for ((k, v) in slots) assertEquals("slot $k for '$phrase'", v, b.second[k])
    }

    @Test fun playOnYouTube() {
        assertRoutes("Play lofi hip hop on YouTube", PlayOnYouTubeHandler, "query" to "lofi hip hop")
        assertRoutes("play arijit singh songs on you tube", PlayOnYouTubeHandler, "query" to "arijit singh songs")
        assertRoutes("watch cat videos on youtube", PlayOnYouTubeHandler, "query" to "cat videos")
        assertRoutes("youtube par arijit ke gaane chalao", PlayOnYouTubeHandler, "query" to "arijit ke gaane")
        assertRoutes("kesariya youtube pe lagao", PlayOnYouTubeHandler, "query" to "kesariya")
        assertEquals(1.0, best("play believer on youtube")!!.second.confidence, 0.0)
    }

    @Test fun playWithoutAppNamedGoesToYouTubeAtLowerConfidence() {
        assertRoutes("play believer by imagine dragons", PlayAnythingHandler, "query" to "believer by imagine dragons")
        assertRoutes("kesariya bajao", PlayAnythingHandler, "query" to "kesariya")
        assertEquals(0.7, best("play believer")!!.second.confidence, 0.0)
        // An app is named: not ours to guess.
        assertNull(PlayAnythingHandler.match(cmd("play believer on spotify")))
        // Words other features own.
        assertNull(PlayAnythingHandler.match(cmd("torch chalao")))
        assertNull(PlayAnythingHandler.match(cmd("alarm lagao")))
    }

    @Test fun search() {
        assertRoutes("search cooking videos on youtube", SearchYouTubeHandler, "query" to "cooking videos")
        assertRoutes("find funny cats on youtube", SearchYouTubeHandler, "query" to "funny cats")
        assertRoutes("search youtube for rain sounds", SearchYouTubeHandler, "query" to "rain sounds")
    }

    @Test fun nthResult() {
        assertRoutes("play the second one", PlayNthResultHandler, "n" to "2")
        assertRoutes("Play the 2nd video", PlayNthResultHandler, "n" to "2")
        assertRoutes("third one", PlayNthResultHandler, "n" to "3")
        assertRoutes("play number 4", PlayNthResultHandler, "n" to "4")
        assertRoutes("open the first result", PlayNthResultHandler, "n" to "1")
        assertRoutes("video number 5", PlayNthResultHandler, "n" to "5")
        assertRoutes("doosra wala chalao", PlayNthResultHandler, "n" to "2")
        assertRoutes("teesra video", PlayNthResultHandler, "n" to "3")
        assertRoutes("play the next one", PlayNthResultHandler, "n" to "next")
    }

    @Test fun mediaKeys() {
        fun action(p: String) = best(p).also { assertEquals(p, MediaControlHandler.id, it!!.first.id) }!!.second["action"]
        assertEquals("PAUSE", action("pause"))
        assertEquals("PAUSE", action("pause the music"))
        assertEquals("PAUSE", action("stop the song"))
        assertEquals("PAUSE", action("gaana band karo"))
        assertEquals("PLAY", action("play"))
        assertEquals("PLAY", action("resume"))
        assertEquals("PLAY", action("play music"))
        assertEquals("PLAY", action("play the video"))
        assertEquals("PLAY", action("continue playing".replace("playing", "the song")))
        assertEquals("TOGGLE", action("play pause"))
        assertEquals("NEXT", action("next"))
        assertEquals("NEXT", action("next song"))
        assertEquals("NEXT", action("skip this song"))
        assertEquals("NEXT", action("play the next song"))
        assertEquals("NEXT", action("agla gaana"))
        assertEquals("PREVIOUS", action("previous song"))
        assertEquals("PREVIOUS", action("play the previous video"))
        assertEquals("PREVIOUS", action("pichla gaana chalao"))
    }

    @Test fun volume() {
        fun op(p: String) = best(p).also { assertEquals(p, VolumeHandler.id, it!!.first.id) }!!.second
        assertEquals("UP", op("volume up")["op"])
        assertEquals("UP", op("Increase the volume")["op"])
        assertEquals("UP", op("turn it up")["op"])
        assertEquals("UP", op("louder")["op"])
        assertEquals("UP", op("awaaz badhao")["op"])
        assertEquals("20 percent", op("increase volume by 20 percent")["level"])
        assertEquals("DOWN", op("volume down")["op"])
        assertEquals("DOWN", op("make it quieter")["op"])
        assertEquals("DOWN", op("awaaz kam karo")["op"])
        assertEquals("SET", op("set volume to 50%")["op"])
        assertEquals("50", op("set volume to 50%")["level"])
        assertEquals("SET", op("volume 7")["op"])
        assertEquals("SET", op("max volume")["op"])
        assertEquals("SET", op("full volume")["op"])
        assertEquals("MUTE", op("mute")["op"])
        assertEquals("UNMUTE", op("unmute the sound")["op"])
        assertEquals("GET", op("what's the volume")["op"])
    }

    @Test fun youtubeKey() {
        val raw = "set youtube key AIzaSyA-bc_DEF1234567890abcdefGHIJKLmno"
        assertEquals(YouTubeKeyHandler.id, best(raw)!!.first.id)
        assertEquals("set", best(raw)!!.second["op"])
        assertEquals("AIzaSyA-bc_DEF1234567890abcdefGHIJKLmno", YouTubeApi.extractKey(raw))
        assertEquals("remove", best("remove youtube key")!!.second["op"])
        assertNull(YouTubeApi.extractKey("set youtube key hello"))
    }

    @Test fun unrelatedPhrasesDontMatch() {
        for (p in listOf("call mom", "send hi to rahul on whatsapp", "set an alarm for 7", "turn on wifi", "what time is it"))
            assertNull(p, best(p))
    }
}
