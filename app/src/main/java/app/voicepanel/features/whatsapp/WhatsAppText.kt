package app.voicepanel.features.whatsapp

import app.voicepanel.core.NameMatcher
import java.net.URLEncoder
import java.util.Locale

/** Splits "rahul sharma i am late" into a contact name and a message, using the contact list. */
object NameSplitter {
    data class Split(val name: String, val message: String, val score: Double)

    /** Names of up to this many words are tried. */
    private const val MAX_NAME_WORDS = 4
    private const val MIN_SCORE = 0.7

    /**
     * Tries every name length and keeps the one whose words best match a contact
     * (ties go to the longer name: "rahul sharma" beats "rahul"). A leading spoken
     * phone number (digit groups) is taken as the name. [message] may be empty.
     */
    fun split(rest: String, contactNames: Collection<String>): Split? {
        val words = rest.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null

        val digitWords = words.takeWhile { w -> w.all { it.isDigit() || it == '+' } }
        if (digitWords.joinToString("").count(Char::isDigit) >= 7) {
            return Split(digitWords.joinToString(" "), words.drop(digitWords.size).joinToString(" "), 1.0)
        }

        val names = contactNames.map(NameMatcher::norm).filter { it.isNotEmpty() }.distinct()
        var best: Split? = null
        for (k in 1..minOf(MAX_NAME_WORDS, words.size)) {
            val q = NameMatcher.norm(words.take(k).joinToString(" "))
            if (q.isEmpty()) continue
            val score = names.maxOfOrNull { NameMatcher.score(q, it) } ?: 0.0
            if (score < MIN_SCORE) continue
            val b = best
            if (b == null || score >= b.score) {
                best = Split(words.take(k).joinToString(" "), words.drop(k).joinToString(" "), score)
            }
        }
        return best
    }
}

/** Phone numbers and links for WhatsApp. */
object WaNumbers {
    /** A spoken/typed name that is really a phone number ("98765 43210"). */
    fun looksLikeNumber(s: String): Boolean =
        s.all { it.isDigit() || it == '+' || it == ' ' || it == '-' } && s.count(Char::isDigit) >= 7

    /**
     * International digits for wa.me ("919876543210"), or null if there are too few digits.
     * Handles "+91 98765-43210", "0091...", trunk "0" ("09876543210") and plain national numbers,
     * adding [defaultCallingCode] (e.g. "91") where the number has none.
     */
    fun toInternational(raw: String, defaultCallingCode: String): String? {
        val trimmed = raw.trim()
        var digits = trimmed.filter(Char::isDigit)
        if (digits.length < 7) return null
        if (trimmed.startsWith("+")) return digits
        if (digits.startsWith("00")) return digits.drop(2)
        if (digits.startsWith("0")) digits = digits.drop(1)
        val cc = defaultCallingCode.filter(Char::isDigit)
        if (cc.isEmpty()) return digits
        // Already has the country code (e.g. "919876543210" saved without "+").
        if (digits.length > 10 && digits.startsWith(cc)) return digits
        return cc + digits
    }

    fun sendLink(number: String, text: String?): String =
        "https://api.whatsapp.com/send?phone=$number" + (text?.let { "&text=" + encode(it) } ?: "")

    fun schemeLink(number: String, text: String?): String =
        "whatsapp://send?phone=$number" + (text?.let { "&text=" + encode(it) } ?: "")

    fun encode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** Country calling code for an ISO country ("IN" -> "91"), or null when unknown. */
    fun callingCode(iso: String?): String? = iso?.uppercase(Locale.ROOT)?.let { CALLING_CODES[it] }

    private val CALLING_CODES = mapOf(
        "IN" to "91", "US" to "1", "CA" to "1", "GB" to "44", "AU" to "61", "NZ" to "64",
        "PK" to "92", "BD" to "880", "NP" to "977", "LK" to "94", "BT" to "975", "MV" to "960",
        "AE" to "971", "SA" to "966", "QA" to "974", "KW" to "965", "OM" to "968", "BH" to "973",
        "SG" to "65", "MY" to "60", "ID" to "62", "TH" to "66", "PH" to "63", "VN" to "84",
        "CN" to "86", "HK" to "852", "JP" to "81", "KR" to "82", "TW" to "886",
        "DE" to "49", "FR" to "33", "IT" to "39", "ES" to "34", "PT" to "351", "NL" to "31",
        "BE" to "32", "CH" to "41", "AT" to "43", "IE" to "353", "SE" to "46", "NO" to "47",
        "DK" to "45", "FI" to "358", "PL" to "48", "RU" to "7", "UA" to "380", "TR" to "90",
        "IL" to "972", "EG" to "20", "NG" to "234", "KE" to "254", "ZA" to "27", "GH" to "233",
        "BR" to "55", "MX" to "52", "AR" to "54", "CO" to "57", "CL" to "56", "PE" to "51",
    )
}

/** Gets the message back in the user's own spelling and casing, which normalization loses. */
object MessageText {
    private data class Tok(val norm: String, val start: Int, val end: Int)

    private fun tokens(raw: String): List<Tok> =
        Regex("\\S+").findAll(raw).mapNotNull { m ->
            val n = m.value.lowercase(Locale.ROOT).replace('’', '\'').replace(Regex("[^\\p{L}\\p{N}'+:#@]"), "")
            if (n.isEmpty()) null else Tok(n, m.range.first, m.range.last + 1)
        }.toList()

    /**
     * The part of [raw] that [normalized] came from. When [toEnd] the message runs to the end
     * of [raw], which keeps words the normalizer drops at the end ("thanks", "now", "please").
     * Falls back to [normalized] when the words can't be lined up.
     */
    fun original(raw: String, normalized: String, toEnd: Boolean): String {
        val want = normalized.split(' ').filter { it.isNotEmpty() }
        if (want.isEmpty()) return normalized
        val toks = tokens(raw)
        val starts = (0..toks.size - want.size).filter { i ->
            want.indices.all { j -> toks[i + j].norm == want[j] }
        }
        val i = (if (toEnd) starts.lastOrNull() else starts.firstOrNull()) ?: return normalized
        val end = if (toEnd) raw.trimEnd().length else toks[i + want.size - 1].end
        val text = raw.substring(toks[i].start, end).trim()
        return text.ifEmpty { normalized }
    }

    /** "i am late" -> "I am late": capital first letter and a standalone "i", only for all-lowercase text. */
    fun polish(message: String): String {
        val m = message.trim()
        if (m.isEmpty() || m != m.lowercase(Locale.ROOT)) return m
        val fixed = m.replace(Regex("(?<![\\p{L}'])i(?=$|[\\s'’,.!?])"), "I")
        return fixed.replaceFirstChar { it.titlecase(Locale.ROOT) }
    }
}
