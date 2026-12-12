package app.voicepanel.core

import java.util.Locale

/**
 * Turns recognizer output into a predictable form for matching:
 * lowercase, punctuation removed, polite filler stripped, common mis-hearings fixed.
 *
 * Hindi / Hinglish: add phrase rewrites to [rewrites] (e.g. "ko call karo" -> ...)
 * or keep them in the feature's own templates. Rewrites run before filler removal.
 */
object TextNormalizer {
    /** Whole-phrase rewrites, applied in order. Keys are regexes on lowercase text. */
    val rewrites: MutableList<Pair<Regex, String>> = mutableListOf(
        Regex("\\bwhats app\\b") to "whatsapp",
        Regex("\\bwhat's app\\b") to "whatsapp",
        Regex("\\byou tube\\b") to "youtube",
        Regex("\\bwhat's\\b") to "what is",
        Regex("\\bwi fi\\b") to "wifi",
        Regex("\\bblue tooth\\b") to "bluetooth",
        Regex("\\bflash light\\b") to "flashlight",
    )

    /** Leading filler phrases removed (repeatedly) from the start of a command. */
    val leadingFillers: MutableList<String> = mutableListOf(
        "ok", "okay", "hey", "hi", "please", "can you", "could you", "would you",
        "will you", "i want to", "i want you to", "i would like to", "i'd like to",
        "go ahead and", "just", "kindly",
    )

    /** Trailing filler removed from the end. */
    val trailingFillers: MutableList<String> = mutableListOf(
        "please", "for me", "now", "right now", "thanks", "thank you",
    )

    fun normalize(input: String): String {
        var s = input.lowercase(Locale.ROOT)
            .replace('’', '\'')
            .replace(Regex("[^\\p{L}\\p{N}'+:#@ ]"), " ") // keep letters, digits, ' + : # @
            .replace(Regex("\\s+"), " ")
            .trim()
        for ((re, rep) in rewrites) s = s.replace(re, rep)
        s = s.replace(Regex("\\s+"), " ").trim()

        var changed = true
        while (changed && s.isNotEmpty()) {
            changed = false
            for (f in leadingFillers) {
                if (s == f) { s = ""; changed = true; break }
                if (s.startsWith("$f ")) { s = s.removePrefix("$f ").trim(); changed = true; break }
            }
        }
        changed = true
        while (changed && s.isNotEmpty()) {
            changed = false
            for (f in trailingFillers) {
                if (s.endsWith(" $f")) { s = s.removeSuffix(" $f").trim(); changed = true; break }
            }
        }
        return s
    }
}
