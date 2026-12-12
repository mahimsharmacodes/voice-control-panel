package app.voicepanel.core

import java.util.Locale

/** Pure-Kotlin fuzzy name matching (unit-tested). Used by [ContactsResolver]; reuse it for app names too. */
object NameMatcher {
    fun norm(s: String): String =
        s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun score(q: String, name: String): Double {
        if (name.isEmpty()) return 0.0
        if (q == name) return 1.0
        if (name.startsWith("$q ") || name.startsWith(q)) return 0.9
        val qw = q.split(' ')
        val nw = name.split(' ')
        if (qw.all { w -> nw.any { it == w } }) return 0.85
        if (qw.all { w -> nw.any { it.startsWith(w) } }) return 0.8
        // Fuzzy, on sound-alike keys: best per-word similarity averaged over the query words.
        val qp = qw.map(::phonetic)
        val np = nw.map(::phonetic)
        val avg = qp.map { w -> np.maxOf { similarity(w, it) } }.average()
        val whole = similarity(qp.joinToString(" "), np.joinToString(" "))
        return maxOf(avg, whole) * 0.85
    }

    /**
     * Rough sound-alike key so spelling variants match (common with Indian names and
     * speech recognition): rahool/rahul, preeti/priti, shweta/sweta, vikas/wikas.
     */
    fun phonetic(word: String): String {
        var w = word
        for ((a, b) in PHONETIC) w = w.replace(a, b)
        // collapse doubled letters
        val sb = StringBuilder()
        for (c in w) if (sb.isEmpty() || sb.last() != c) sb.append(c)
        return sb.toString()
    }

    private val PHONETIC = listOf(
        "ph" to "f", "kh" to "k", "gh" to "g", "th" to "t", "dh" to "d", "bh" to "b",
        "sh" to "s", "ch" to "c", "oo" to "u", "ee" to "i", "aa" to "a", "w" to "v",
        "z" to "j", "q" to "k", "y" to "i",
    )

    fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val max = maxOf(a.length, b.length)
        if (max == 0) return 1.0
        return 1.0 - levenshtein(a, b).toDouble() / max
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}
