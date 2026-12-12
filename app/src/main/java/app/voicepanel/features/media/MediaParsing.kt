package app.voicepanel.features.media

import java.net.URLEncoder

/**
 * Pure text helpers for the media feature (no Android classes, so they are unit-tested on the JVM).
 */
object Ordinals {
    private val words: Map<String, Int> = buildMap {
        val en = listOf(
            "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth",
        )
        val num = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
        en.forEachIndexed { i, w -> put(w, i + 1) }
        num.forEachIndexed { i, w -> put(w, i + 1) }
        listOf("1st", "2nd", "3rd", "4th", "5th", "6th", "7th", "8th", "9th", "10th")
            .forEachIndexed { i, w -> put(w, i + 1) }
        // Hinglish (Roman script), with common spellings.
        for (w in listOf("pehla", "pehli", "pehle", "pahla", "pahli", "pahle", "ek")) put(w, 1)
        for (w in listOf("doosra", "doosri", "doosre", "dusra", "dusri", "dusre", "do")) put(w, 2)
        for (w in listOf("teesra", "teesri", "teesre", "tisra", "tisri", "tisre", "teen")) put(w, 3)
        for (w in listOf("chautha", "chauthi", "chauthe", "char", "chaar")) put(w, 4)
        for (w in listOf("paanchva", "panchva", "paanchvi", "panchvi", "paanch", "panch")) put(w, 5)
    }

    /** "second" -> 2, "2nd" -> 2, "2" -> 2, "number 2" -> 2, "doosra" -> 2. Null if not an ordinal 1..10. */
    fun parse(text: String): Int? {
        val t = text.trim().removePrefix("number ").removePrefix("no ").trim()
        words[t]?.let { return it }
        return t.toIntOrNull()?.takeIf { it in 1..10 }
    }
}

/** Spoken volume levels -> percent (0..100). */
object VolumeLevels {
    private val tens = mapOf(
        "ten" to 10, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90, "hundred" to 100,
        "one hundred" to 100,
    )
    private val small = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
    )

    /**
     * "50" / "50 percent" / "fifty" -> 50; "max" / "full" -> 100; "half" -> 50; "zero" -> 0.
     * A bare number 0..10 with no "percent" is read on a 0-10 scale ("volume 7" -> 70).
     */
    fun parsePercent(text: String): Int? {
        var t = text.trim()
        var explicitPercent = false
        for (suffix in listOf(" percent", " per cent", " pc", "%")) {
            if (t.endsWith(suffix)) { t = t.removeSuffix(suffix).trim(); explicitPercent = true }
        }
        when (t) {
            "max", "maximum", "full", "highest", "poora", "pura", "100" -> return 100
            "half", "aadha", "adha" -> return 50
            "min", "minimum", "lowest", "zero", "0" -> return 0
        }
        val n = t.toIntOrNull() ?: tens[t] ?: small[t] ?: return null
        if (n < 0 || n > 100) return null
        return if (!explicitPercent && n <= 10) n * 10 else n
    }
}

/** YouTube Data API v3 helpers: URL building and a tiny, dependency-free response parser. */
object YouTubeApi {
    data class Video(val id: String, val title: String)

    const val YOUTUBE_PACKAGE = "com.google.android.youtube"

    fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")

    fun searchUrl(query: String, key: String, maxResults: Int = 10): String =
        "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&safeSearch=none" +
            "&maxResults=$maxResults&q=${encode(query)}&key=${encode(key)}"

    fun resultsPageUrl(query: String): String =
        "https://www.youtube.com/results?search_query=${encode(query)}"

    fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

    private val videoIdRe = Regex("\"videoId\"\\s*:\\s*\"([A-Za-z0-9_-]{6,20})\"")
    private val titleRe = Regex("\"title\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    private val errorMessageRe = Regex("\"error\"\\s*:\\s*\\{.*?\"message\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"", RegexOption.DOT_MATCHES_ALL)
    private val reasonRe = Regex("\"reason\"\\s*:\\s*\"([^\"]*)\"")

    /** Videos in order from a search.list response. The title is the first "title" after each videoId. */
    fun parseSearch(json: String): List<Video> {
        val out = mutableListOf<Video>()
        val ids = videoIdRe.findAll(json).toList()
        ids.forEachIndexed { i, m ->
            val end = if (i + 1 < ids.size) ids[i + 1].range.first else json.length
            val title = titleRe.find(json.substring(m.range.last + 1, end))?.groupValues?.get(1)
            out += Video(m.groupValues[1], unescape(title ?: ""))
        }
        return out.distinctBy { it.id }
    }

    /** A short spoken reason for an API error response, or null if it isn't one. */
    fun errorReason(json: String): String? {
        val message = errorMessageRe.find(json)?.groupValues?.get(1) ?: return null
        val reason = reasonRe.find(json)?.groupValues?.get(1).orEmpty()
        return when {
            reason.contains("quota", true) || message.contains("quota", true) ->
                "the YouTube API's daily limit is used up"
            reason.contains("keyInvalid", true) || message.contains("API key not valid", true) ->
                "the YouTube API key isn't valid"
            reason.contains("forbidden", true) || reason.contains("blocked", true) ||
                message.contains("not been used", true) || message.contains("disabled", true) ->
                "the YouTube API key isn't allowed to search. Enable YouTube Data API v3 for it"
            else -> "YouTube said: " + unescape(message)
        }
    }

    /** JSON string escapes plus the HTML entities the API puts in titles. */
    fun unescape(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n' -> sb.append(' ')
                    't' -> sb.append(' ')
                    'r' -> {}
                    'u' -> if (i + 5 < s.length) {
                        s.substring(i + 2, i + 6).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                        i += 4
                    }
                    else -> sb.append(n)
                }
                i += 2
            } else {
                sb.append(c); i++
            }
        }
        return sb.toString()
            .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
            .trim()
    }

    private val keyRe = Regex("(?i)\\bkey\\b\\s*(?:to|is|=|:)?\\s*([A-Za-z0-9_-]{30,60})(?![A-Za-z0-9_-])")

    /** Pulls an API key out of the raw (case-preserving) command, e.g. "set youtube key AIza...". */
    fun extractKey(raw: String): String? = keyRe.find(raw)?.groupValues?.get(1)
}
