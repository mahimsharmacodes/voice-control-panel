package app.voicepanel.features.phonecontrol

import app.voicepanel.core.NameMatcher

/**
 * Pure helpers for the phone-control feature (no Android calls, unit-tested).
 */
object PhoneParsing {

    private val WORD_NUMBERS = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        "fifteen" to 15, "twenty" to 20, "twenty five" to 25, "thirty" to 30,
        "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70,
        "seventy five" to 75, "eighty" to 80, "ninety" to 90, "hundred" to 100,
        "one hundred" to 100, "a hundred" to 100,
        "half" to 50, "full" to 100, "max" to 100, "maximum" to 100, "highest" to 100,
        "min" to 0, "minimum" to 0, "lowest" to 0,
    )

    /**
     * A level 0..100 from "50", "50 percent", "fifty", "half", "max"... or null.
     * Plain numbers up to 15 without "percent" are read as a 0..15 volume-style step
     * only when [stepMax] is given (e.g. "volume 7" on a 15-step phone): then they
     * are returned as a percentage of [stepMax].
     */
    fun parseLevel(text: String, stepMax: Int? = null): Int? {
        val t = text.trim().lowercase()
        val hasPercent = Regex("\\b(percent|per cent|pc|%)\\b").containsMatchIn(t) || t.endsWith("%")
        val core = t.replace(Regex("\\b(percent|per cent|pc|level|the|to|at|%)\\b"), " ")
            .replace("%", " ").replace(Regex("\\s+"), " ").trim()
        val n = core.toIntOrNull() ?: WORD_NUMBERS[core] ?: return null
        if (n < 0) return null
        if (!hasPercent && stepMax != null && n <= stepMax && n <= 15 && core.all { it.isDigit() }) {
            return (n * 100 + stepMax / 2) / stepMax
        }
        return n.coerceAtMost(100)
    }

    /** Maps a 0..100 level onto [min]..[max]. */
    fun scale(percent: Int, min: Int, max: Int): Int =
        min + ((max - min) * percent.coerceIn(0, 100) + 50) / 100

    // ---- custom shortcuts ---------------------------------------------------------

    /** Splits "turn on silent mode and then turn off wifi" into separate commands. */
    fun splitActions(text: String): List<String> =
        text.split(Regex("\\s*(?:,|\\band then\\b|\\bthen\\b|\\bafter that\\b|\\bphir\\b|\\baur\\b|\\band\\b)\\s*"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /** Shortcut trigger in a stable form: lowercase words only. */
    fun normalizeTrigger(s: String): String = NameMatcher.norm(s)

    private const val SEP_FIELD = '\t'
    private const val SEP_ACTION = '\u001F'

    /** Encodes shortcuts one per line: trigger TAB action US action ... */
    fun encodeShortcuts(map: Map<String, List<String>>): String =
        map.entries.joinToString("\n") { (k, v) ->
            k.replace('\n', ' ').replace(SEP_FIELD, ' ') + SEP_FIELD +
                v.joinToString(SEP_ACTION.toString()) { it.replace('\n', ' ').replace(SEP_FIELD, ' ').replace(SEP_ACTION, ' ') }
        }

    fun decodeShortcuts(s: String?): LinkedHashMap<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        if (s.isNullOrBlank()) return out
        for (line in s.split('\n')) {
            val i = line.indexOf(SEP_FIELD)
            if (i <= 0) continue
            val actions = line.substring(i + 1).split(SEP_ACTION).map { it.trim() }.filter { it.isNotEmpty() }
            if (actions.isNotEmpty()) out[line.substring(0, i)] = actions
        }
        return out
    }

    // ---- toggles -------------------------------------------------------------------

    /** "on"/"off" words, English and Hinglish. Null when not a state word. */
    fun onOff(word: String): Boolean? = when (word.trim()) {
        "on", "enable", "start", "activate", "chalu", "chalu karo", "on karo", "jalao", "jala do" -> true
        "off", "disable", "stop", "deactivate", "band", "band karo", "off karo", "bujhao", "bujha do" -> false
        else -> null
    }
}

/** One launchable app. */
data class AppEntry(val label: String, val packageName: String, val className: String)

/** Fuzzy app-name matching on top of [NameMatcher]. Pure. */
object AppMatcher {
    /** Spoken nicknames -> words that appear in the real app label. */
    val ALIASES: Map<String, String> = mapOf(
        "insta" to "instagram", "ig" to "instagram", "fb" to "facebook", "yt" to "youtube",
        "gpay" to "gpay", "g pay" to "gpay", "google pay" to "gpay",
        "play store" to "play store", "playstore" to "play store", "store" to "play store",
        "maps" to "maps", "map" to "maps", "google maps" to "maps",
        "gallery" to "gallery", "photos" to "photos", "pictures" to "gallery",
        "settings" to "settings", "setting" to "settings",
        "calculator" to "calculator", "calc" to "calculator",
        "dialer" to "phone", "phone app" to "phone", "contacts" to "contacts",
        "messages" to "messages", "sms" to "messages", "texts" to "messages",
        "browser" to "chrome", "files" to "files", "file manager" to "files",
        "clock" to "clock", "calendar" to "calendar", "mail" to "gmail", "email" to "gmail",
        "x" to "x", "twitter" to "x", "paytm" to "paytm", "phonepe" to "phonepe", "phone pe" to "phonepe",
        "whats app" to "whatsapp", "you tube" to "youtube", "spotify" to "spotify",
    )

    /** Label words to fall back to when the alias label is not installed (e.g. Gallery vs Photos). */
    private val FALLBACKS: Map<String, List<String>> = mapOf(
        "gallery" to listOf("photos", "album"),
        "photos" to listOf("gallery"),
        "files" to listOf("file manager", "my files", "files by google"),
        "messages" to listOf("messaging", "sms"),
        "browser" to listOf("chrome", "internet", "browser"),
        "chrome" to listOf("internet", "browser"),
        "gmail" to listOf("email", "mail"),
        "x" to listOf("twitter"),
    )

    data class Ranked(val app: AppEntry, val score: Double)

    /** Cleans the spoken app name: drops "the", "app", "application". */
    fun cleanQuery(q: String): String =
        NameMatcher.norm(q)
            .replace(Regex("^(the|my) "), "")
            .replace(Regex(" (app|application|ap)$"), "")
            .trim()

    /** Best matches first, only those scoring at least [minScore]. */
    fun rank(query: String, apps: List<AppEntry>, minScore: Double = 0.6): List<Ranked> {
        val q = cleanQuery(query)
        if (q.isEmpty()) return emptyList()
        val queries = buildList {
            add(q)
            ALIASES[q]?.let { add(it) }
            ALIASES[q]?.let { a -> FALLBACKS[a]?.let { addAll(it) } }
            FALLBACKS[q]?.let { addAll(it) }
        }.distinct()
        return apps.map { app ->
            val label = NameMatcher.norm(app.label)
            val compactLabel = label.replace(" ", "")
            val s = queries.withIndex().maxOf { (i, qq) ->
                // Alias/fallback guesses rank a little below the literal name.
                val penalty = if (i == 0) 0.0 else 0.02 * i
                val base = maxOf(
                    NameMatcher.score(qq, label),
                    if (qq.replace(" ", "") == compactLabel) 1.0 else 0.0,
                )
                base - penalty
            }
            Ranked(app, s)
        }.filter { it.score >= minScore }
            .sortedWith(compareByDescending<Ranked> { it.score }.thenBy { it.app.label.length })
    }

    /**
     * True when the top two are too close to choose between and are different apps,
     * so the user should be asked.
     */
    fun isAmbiguous(ranked: List<Ranked>): Boolean {
        if (ranked.size < 2) return false
        val (a, b) = ranked
        if (a.score >= 0.999) return false
        return a.app.packageName != b.app.packageName && a.score - b.score < 0.03
    }
}
