package app.voicepanel.core

/**
 * Tiny phrase-template language for matching normalized commands.
 *
 *   call {name}                      -> slot "name"
 *   [please] call {name}             -> optional word(s)
 *   (call|dial|phone) {name}         -> alternatives (may contain spaces: (turn on|switch on))
 *   [(the|a)] ...                    -> optional alternatives
 *   send {message} to {name}         -> several slots; slots are lazy, so text after
 *                                       the last literal goes to the final slot
 *
 * Matching is whole-phrase (anchored) on normalized text (see [TextNormalizer]).
 * Slot values are trimmed. Slot names: letters and digits only.
 */
class Template(val pattern: String) {
    private val regex: Regex = compile(pattern)
    private val slotNames: List<String> =
        Regex("\\{([A-Za-z][A-Za-z0-9]*)\\}").findAll(pattern).map { it.groupValues[1] }.toList()

    fun match(text: String): Map<String, String>? {
        val m = regex.matchEntire(" " + text.trim().replace(Regex("\\s+"), " ") + " ") ?: return null
        val out = LinkedHashMap<String, String>()
        for (name in slotNames) {
            val v = m.groups[name]?.value?.trim() ?: continue
            if (v.isEmpty()) return null
            out[name] = v
        }
        return out
    }

    override fun toString() = pattern

    companion object {
        private fun tokenize(p: String): List<String> {
            val tokens = mutableListOf<String>()
            val sb = StringBuilder()
            var depth = 0
            for (c in p.trim()) {
                when {
                    c == '[' || c == '(' -> { depth++; sb.append(c) }
                    c == ']' || c == ')' -> { depth--; sb.append(c) }
                    c.isWhitespace() && depth == 0 -> {
                        if (sb.isNotEmpty()) { tokens += sb.toString(); sb.clear() }
                    }
                    else -> sb.append(c)
                }
            }
            if (sb.isNotEmpty()) tokens += sb.toString()
            require(depth == 0) { "Unbalanced brackets in template: $p" }
            return tokens
        }

        /** Regex for a token; every piece consumes exactly one trailing space. */
        private fun tokenRegex(t: String): String = when {
            t.startsWith("[") && t.endsWith("]") ->
                "(?:" + tokenize(t.substring(1, t.length - 1)).joinToString("") { tokenRegex(it) } + ")?"
            t.startsWith("(") && t.endsWith(")") ->
                "(?:" + splitTopLevel(t.substring(1, t.length - 1)).joinToString("|") { alt ->
                    tokenize(alt).joinToString("") { tokenRegex(it) }
                } + ")"
            t.startsWith("{") && t.endsWith("}") ->
                "(?<${t.substring(1, t.length - 1)}>.+?) "
            else -> Regex.escape(t.lowercase()) + " "
        }

        private fun splitTopLevel(s: String): List<String> {
            val parts = mutableListOf<String>()
            val sb = StringBuilder()
            var depth = 0
            for (c in s) {
                when {
                    c == '[' || c == '(' -> { depth++; sb.append(c) }
                    c == ']' || c == ')' -> { depth--; sb.append(c) }
                    c == '|' && depth == 0 -> { parts += sb.toString(); sb.clear() }
                    else -> sb.append(c)
                }
            }
            parts += sb.toString()
            return parts
        }

        private fun compile(p: String): Regex =
            Regex("^ " + tokenize(p).joinToString("") { tokenRegex(it) } + "$")
    }
}

/** Several templates; the first one that matches wins. */
class Templates(vararg patterns: String) {
    val all: List<Template> = patterns.map { Template(it) }
    fun match(text: String): Map<String, String>? {
        for (t in all) t.match(text)?.let { return it }
        return null
    }
}
