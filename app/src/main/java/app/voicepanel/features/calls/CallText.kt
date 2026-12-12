package app.voicepanel.features.calls

import app.voicepanel.core.NameMatcher
import java.util.Calendar
import java.util.Locale

/**
 * Pure text helpers for calls and SMS (no Android APIs, unit-tested):
 * spoken phone numbers, picking from a "which one?" list, splitting "text rahul i'm late"
 * into name and message, phone-number labels, and spoken times.
 */
object CallText {

    // ---- phone numbers ------------------------------------------------------------

    private val DIGIT_WORDS = mapOf(
        "zero" to '0', "oh" to '0', "o" to '0', "one" to '1', "two" to '2', "to" to '2', "too" to '2',
        "three" to '3', "four" to '4', "for" to '4', "five" to '5', "six" to '6', "seven" to '7',
        "eight" to '8', "nine" to '9',
    )

    /**
     * Reads a spoken phone number: "98765 43210", "+91 98765-43210", "nine eight seven double
     * six ...", "number 100". Returns the dialable string ("+919876543210") or null when [text]
     * is not purely a number (or has fewer than 3 digits).
     */
    fun parseNumber(text: String): String? {
        val words = text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9+ ]"), " ")
            .split(' ').filter { it.isNotEmpty() }.toMutableList()
        if (words.firstOrNull() == "number") words.removeAt(0)
        if (words.isEmpty()) return null
        val sb = StringBuilder()
        var repeat = 1
        for ((i, w) in words.withIndex()) {
            when {
                (w == "plus" || w == "+") && i == 0 -> sb.append('+')
                w.startsWith("+") && i == 0 && w.drop(1).all(Char::isDigit) && w.length > 1 -> sb.append(w)
                w == "double" -> repeat = 2
                w == "triple" -> repeat = 3
                w.all(Char::isDigit) -> {
                    sb.append(w.first().toString().repeat(repeat)).append(w.drop(1)); repeat = 1
                }
                // "to"/"for"/"o" only count as digits next to other digits, never alone.
                w in DIGIT_WORDS -> { sb.append(DIGIT_WORDS.getValue(w).toString().repeat(repeat)); repeat = 1 }
                else -> return null
            }
        }
        if (repeat != 1) return null
        val digits = sb.count(Char::isDigit)
        if (digits < 3) return null
        // Words like "to"/"for" alone must not turn a name into a number.
        if (words.none { it.any(Char::isDigit) } && words.size < 3) return null
        return sb.toString()
    }

    /** Last 10 digits, for comparing numbers stored with/without country code. */
    fun numberKey(number: String): String = number.filter(Char::isDigit).takeLast(10)

    /** True for real phone numbers (not short codes or "VM-HDFCBK" style senders). */
    fun isDialable(address: String): Boolean = address.count(Char::isDigit) >= 6 && address.none { it.isLetter() }

    /** Speaks digits in groups: "98765 43210" -> "9 8 7 6 5, 4 3 2 1 0". */
    fun spokenNumber(number: String): String =
        number.filter { it.isDigit() || it == '+' }.chunked(5).joinToString(", ") { it.toList().joinToString(" ") }

    // ---- picking from a short list ------------------------------------------------

    private val ORDINALS = listOf(
        setOf("first", "1", "1st", "one", "pehla", "pehle", "pahla", "pahle", "top"),
        setOf("second", "2", "2nd", "two", "dusra", "doosra", "dusre", "doosre"),
        setOf("third", "3", "3rd", "three", "teesra", "tisra", "teesre", "tisre"),
        setOf("fourth", "4", "4th", "four", "chautha"),
        setOf("fifth", "5", "5th", "five", "panchva"),
    )
    private val PICK_FILLER = setOf(
        "the", "one", "number", "wala", "vala", "wali", "vali", "option", "call", "please", "him", "her", "to", "on",
    )

    /**
     * Index into [options] for an answer like "the second one", "Rahul Verma", "verma",
     * "last", "dusra wala". Null when nothing fits.
     */
    fun pickOption(answer: String, options: List<String>): Int? {
        if (options.isEmpty()) return null
        val q = NameMatcher.norm(answer)
        val words = q.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        if (words.any { it == "last" || it == "aakhri" || it == "akhri" }) return options.lastIndex
        // Ordinal words, ignoring filler: "the second one" -> second.
        val meaningful = words.filter { it !in PICK_FILLER || ORDINALS.any { o -> it in o } }
        if (meaningful.size <= 2) {
            for (w in meaningful) {
                val idx = ORDINALS.indexOfFirst { w in it }
                if (idx in options.indices && !(w == "one" && meaningful.size > 1)) return idx
            }
        }
        val cleaned = words.filter { it !in PICK_FILLER }.joinToString(" ").ifEmpty { q }
        val scored = options.mapIndexed { i, o -> i to NameMatcher.score(cleaned, NameMatcher.norm(o)) }
            .sortedByDescending { it.second }
        val best = scored.first()
        if (best.second < 0.6) return null
        // Too close to call ("rahul" for "Rahul Verma" / "Rahul Sharma"): no pick.
        if (scored.size > 1 && scored[1].second >= best.second - 0.02 && best.second < 1.0) return null
        return best.first
    }

    /**
     * Given match scores of distinct people (best first), the index to use without asking,
     * or null when it is close enough that we should ask "which one?".
     */
    fun decisive(scores: List<Double>): Int? {
        if (scores.isEmpty()) return null
        if (scores.size == 1) return 0
        val (a, b) = scores[0] to scores[1]
        if (a >= 1.0 && b < 1.0) return 0
        return if (a - b >= 0.08) 0 else null
    }

    // ---- "message rahul sharma i'm late" ------------------------------------------

    /**
     * Possible (name, message) splits of [text], shortest name first, at most [maxNameWords]
     * words of name. Every split has a non-empty message. A leading spoken number is offered
     * as one split. Pick the split whose name best matches a contact.
     */
    fun nameMessageSplits(text: String, maxNameWords: Int = 4): List<Pair<String, String>> {
        val w = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val out = ArrayList<Pair<String, String>>()
        // Longest leading run that reads as a number, if any.
        for (k in minOf(w.size - 1, 16) downTo 1) {
            val head = w.take(k).joinToString(" ")
            if (parseNumber(head) != null && w.take(k).any { it.any(Char::isDigit) || it in DIGIT_WORDS }) {
                out += head to w.drop(k).joinToString(" ")
                break
            }
        }
        for (k in 1..minOf(maxNameWords, w.size - 1)) {
            out += w.take(k).joinToString(" ") to w.drop(k).joinToString(" ")
        }
        return out.distinct()
    }

    /** Index of the split to use from (split, best contact score): best score, ties go to the longer name. */
    fun bestSplit(scores: List<Double>, nameWordCounts: List<Int>): Int? {
        var best: Int? = null
        for (i in scores.indices) {
            if (scores[i] < 0.7) continue
            val b = best
            if (b == null || scores[i] > scores[b] + 0.001 ||
                (scores[i] >= scores[b] - 0.001 && nameWordCounts[i] > nameWordCounts[b])
            ) best = i
        }
        return best
    }

    // ---- number labels: "call rahul mobile" ---------------------------------------

    enum class Label(val words: Set<String>) {
        MOBILE(setOf("mobile", "cell", "cellphone")),
        HOME(setOf("home", "landline", "ghar")),
        WORK(setOf("work", "office")),
    }

    /** Splits a trailing number label off a spoken name: "rahul on his mobile" -> ("rahul", MOBILE). */
    fun splitLabel(name: String): Pair<String, Label?> {
        val words = name.trim().split(' ').toMutableList()
        if (words.size < 2) return name.trim() to null
        val label = Label.entries.firstOrNull { words.last() in it.words } ?: return name.trim() to null
        words.removeAt(words.lastIndex)
        while (words.size > 1 && words.last() in setOf("on", "at", "his", "her", "their", "the", "ke", "ka", "number", "phone")) {
            words.removeAt(words.lastIndex)
        }
        // "on" can be the last word of a name only via the loop above, keep at least one word.
        return words.joinToString(" ") to label
    }

    /** Does a contact's number label ("Mobile", "Work", custom...) fit [label]? */
    fun labelFits(contactLabel: String?, label: Label): Boolean {
        val l = contactLabel?.lowercase(Locale.ROOT) ?: return false
        return label.words.any { l.contains(it) } || (label == Label.MOBILE && l.contains("phone") && !l.contains("work"))
    }

    // ---- keeping the user's own wording -------------------------------------------

    private fun simpleNorm(s: String): String = s.lowercase(Locale.ROOT).replace('\u2019', '\'')
        .replace(Regex("[^\\p{L}\\p{N}'+:#@ ]"), " ").replace(Regex("\\s+"), " ").trim()

    /**
     * Recovers a slot as the user said it (case, punctuation, trailing "please"/"thanks"
     * that normalization dropped) from the raw recognizer text. [slot] is the normalized slot
     * value; [isLast] means it was the last slot, so everything after it in [raw] belongs to it.
     * Falls back to [slot].
     */
    fun original(raw: String, slot: String, isLast: Boolean): String {
        val words = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val want = simpleNorm(slot)
        if (want.isEmpty()) return slot
        for (i in words.indices.reversed()) {
            for (j in i + 1..words.size) {
                val got = simpleNorm(words.subList(i, j).joinToString(" "))
                if (got.length > want.length) break
                if (got == want) {
                    return (if (isLast) words.subList(i, words.size) else words.subList(i, j)).joinToString(" ")
                }
            }
        }
        return slot
    }

    // ---- spoken times -------------------------------------------------------------

    /** "just now", "5 minutes ago", "at 3:40 PM", "yesterday at 9:05 AM", "on 12 March". */
    fun spokenWhen(time: Long, now: Long, locale: Locale = Locale.getDefault()): String {
        val diffMin = (now - time) / 60_000
        if (diffMin < 1) return "just now"
        if (diffMin == 1L) return "a minute ago"
        if (diffMin < 60) return "$diffMin minutes ago"
        val t = Calendar.getInstance().apply { timeInMillis = time }
        val n = Calendar.getInstance().apply { timeInMillis = now }
        val clock = String.format(
            locale, "%d:%02d %s",
            (t.get(Calendar.HOUR) + 11) % 12 + 1, t.get(Calendar.MINUTE), if (t.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM",
        )
        val days = dayNumber(n) - dayNumber(t)
        return when {
            days <= 0L -> "at $clock"
            days == 1L -> "yesterday at $clock"
            days < 7 -> "on " + t.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, locale)
            else -> "on ${t.get(Calendar.DAY_OF_MONTH)} " + t.getDisplayName(Calendar.MONTH, Calendar.LONG, locale)
        }
    }

    private fun dayNumber(c: Calendar): Long =
        (c.timeInMillis + c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)) / 86_400_000L

    /** Shortens long texts for speech. */
    fun forSpeech(body: String, max: Int = 300): String {
        val b = body.replace(Regex("\\s+"), " ").trim()
        if (b.length <= max) return b
        val cut = b.lastIndexOf(' ', max).takeIf { it > max / 2 } ?: max
        return b.substring(0, cut) + "… and more"
    }
}
