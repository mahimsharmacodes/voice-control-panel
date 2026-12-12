package app.voicepanel.features.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaParsingTest {
    @Test fun ordinals() {
        assertEquals(1, Ordinals.parse("first"))
        assertEquals(2, Ordinals.parse("2nd"))
        assertEquals(3, Ordinals.parse("3"))
        assertEquals(4, Ordinals.parse("number 4"))
        assertEquals(2, Ordinals.parse("dusra"))
        assertNull(Ordinals.parse("lofi"))
        assertNull(Ordinals.parse("42"))
    }

    @Test fun volumeLevels() {
        assertEquals(50, VolumeLevels.parsePercent("50"))
        assertEquals(50, VolumeLevels.parsePercent("50 percent"))
        assertEquals(5, VolumeLevels.parsePercent("5 percent"))
        assertEquals(70, VolumeLevels.parsePercent("7"))
        assertEquals(70, VolumeLevels.parsePercent("seven"))
        assertEquals(30, VolumeLevels.parsePercent("thirty"))
        assertEquals(100, VolumeLevels.parsePercent("max"))
        assertEquals(50, VolumeLevels.parsePercent("half"))
        assertEquals(0, VolumeLevels.parsePercent("zero"))
        assertNull(VolumeLevels.parsePercent("up"))
        assertNull(VolumeLevels.parsePercent("150"))
    }

    @Test fun urls() {
        assertEquals(
            "https://www.youtube.com/results?search_query=lofi+hip+hop+%26+jazz",
            YouTubeApi.resultsPageUrl("lofi hip hop & jazz"),
        )
        val u = YouTubeApi.searchUrl("arijit", "KEY", 10)
        assertTrue(u.startsWith("https://www.googleapis.com/youtube/v3/search?"))
        assertTrue(u.contains("type=video") && u.contains("q=arijit") && u.contains("key=KEY") && u.contains("maxResults=10"))
    }

    private val sample = """
        {
          "kind": "youtube#searchListResponse",
          "items": [
            {
              "kind": "youtube#searchResult",
              "id": { "kind": "youtube#video", "videoId": "jfKfPfyJRdk" },
              "snippet": {
                "channelId": "UCSJ4gkVC6NrvII8umztf0Ow",
                "title": "lofi hip hop radio 📚 - beats to relax/study to",
                "thumbnails": { "default": { "url": "https://i.ytimg.com/vi/jfKfPfyJRdk/default.jpg" } },
                "channelTitle": "Lofi Girl"
              }
            },
            {
              "kind": "youtube#searchResult",
              "id": { "kind": "youtube#video", "videoId": "5qap5aO4i9A" },
              "snippet": { "title": "Tom &amp; Jerry &quot;Best&quot; \"cut\"", "channelTitle": "X" }
            }
          ]
        }
    """.trimIndent()

    @Test fun parseSearch() {
        val v = YouTubeApi.parseSearch(sample)
        assertEquals(listOf("jfKfPfyJRdk", "5qap5aO4i9A"), v.map { it.id })
        assertEquals("lofi hip hop radio 📚 - beats to relax/study to", v[0].title)
        assertEquals("Tom & Jerry \"Best\" \"cut\"", v[1].title)
        assertEquals(emptyList<YouTubeApi.Video>(), YouTubeApi.parseSearch("""{"items": []}"""))
    }

    @Test fun errors() {
        val quota = """{"error":{"code":403,"message":"The request cannot be completed because you have exceeded your <a href=\"/youtube/v3/getting-started#quota\">quota</a>.","errors":[{"reason":"quotaExceeded"}]}}"""
        assertTrue(YouTubeApi.errorReason(quota)!!.contains("daily limit"))
        val bad = """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","errors":[{"reason":"badRequest"}]}}"""
        assertTrue(YouTubeApi.errorReason(bad)!!.contains("isn't valid"))
        assertNull(YouTubeApi.errorReason(sample))
    }
}
