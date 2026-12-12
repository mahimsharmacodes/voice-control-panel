package app.voicepanel.features.notifications

import app.voicepanel.core.NameMatcher

/**
 * Pure logic for the Notifications feature (no Android types, unit-tested):
 * cleaning titles, grouping, building the spoken summary, and splitting
 * "reply to <name> <message>" into a name and a message.
 */
data class Note(
    val key: String,
    val app: String,
    /** Who or what the notification is from, e.g. "Rahul" or "Family". */
    val title: String,
    val text: String,
    val postTime: Long = 0,
    val canReply: Boolean = false,
    val packageName: String = "",
)

object Notes {
    const val MAX_READ = 5
    private const val MAX_TEXT = 140

    /** "Rahul (3 messages)" -> "Rahul", "Family: Rahul" stays (group: sender). */
    fun cleanTitle(title: String): String = title
        .replace(Regex("\\s*\\(\\d+\\s+\\w+\\)\\s*$"), "")
        .replace(Regex("\\s*[·•]\\s*\\d+\\s+\\w+\\s*$"), "")
        .trim()

    fun shorten(text: String, max: Int = MAX_TEXT): String {
        val t = text.replace(Regex("\\s+"), " ").trim()
        if (t.length <= max) return t
        val cut = t.substring(0, max)
        val sp = cut.lastIndexOf(' ')
        return (if (sp > max / 2) cut.substring(0, sp) else cut) + "…"
    }

    /** One entry per app + title (newest kept), newest first. */
    fun dedupe(notes: List<Note>): List<Note> =
        notes.sortedByDescending { it.postTime }
            .distinctBy { it.app.lowercase() + "|" + cleanTitle(it.title).lowercase() }

    /** Keep notes whose app name matches [app] (spoken, fuzzy). */
    fun fromApp(notes: List<Note>, app: String): List<Note> {
        val q = NameMatcher.norm(app)
        if (q.isEmpty()) return notes
        return notes.filter {
            NameMatcher.score(q, NameMatcher.norm(it.app)) >= 0.8 ||
                NameMatcher.score(q, NameMatcher.norm(it.packageName.substringAfterLast('.'))) >= 0.8
        }
    }

    fun line(n: Note): String {
        val title = cleanTitle(n.title)
        val text = shorten(n.text)
        return buildString {
            append(n.app)
            if (title.isNotEmpty() && !title.equals(n.app, ignoreCase = true)) append(", ").append(title)
            if (text.isNotEmpty()) append(": ").append(text)
            if (last() !in ".!?…") append('.')
        }
    }

    /** Spoken summary of up to [MAX_READ] notifications. [what] is e.g. "notifications" or "WhatsApp notifications". */
    fun summary(notes: List<Note>, what: String = "notifications"): String {
        if (notes.isEmpty()) return "You have no $what."
        val list = dedupe(notes)
        val head = if (list.size == 1) "You have 1 notification." else "You have ${list.size} notifications."
        val body = list.take(MAX_READ).joinToString(" ") { line(it) }
        val more = if (list.size > MAX_READ) " And ${list.size - MAX_READ} more." else ""
        return "$head $body$more"
    }

    data class Target(val note: Note, val message: String, val score: Double)

    /**
     * Splits "rahul i am coming" into the replyable note whose title best matches a
     * leading run of words, and the rest as the message. Message may be empty.
     * Returns null if no title matches well enough.
     */
    fun splitReply(rest: String, replyable: List<Note>, minScore: Double = 0.75): Target? {
        val restWords = rest.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (restWords.isEmpty()) return null
        val words = restWords.map { NameMatcher.norm(it) }
        var best: Target? = null
        for (n in replyable) {
            val names = nameForms(n.title)
            for (k in 1..minOf(words.size, 5)) {
                val q = words.take(k).filter { it.isNotEmpty() }.joinToString(" ")
                if (q.isEmpty()) continue
                val s = names.maxOf { NameMatcher.score(q, it) }
                // Prefer longer exact-ish name runs: small bonus per word.
                val score = s + k * 0.001
                if (s >= minScore && (best == null || score > best.score)) {
                    best = Target(n, restWords.drop(k).joinToString(" ").trim(), score)
                }
            }
        }
        return best
    }

    /** Ways a title can be said: full, cleaned, group name or sender for "Group: Sender". */
    fun nameForms(title: String): List<String> {
        val t = cleanTitle(title)
        val forms = linkedSetOf(NameMatcher.norm(t))
        if (':' in t) t.split(':').map { NameMatcher.norm(it) }.filter { it.isNotEmpty() }.forEach { forms += it }
        return forms.filter { it.isNotEmpty() }.ifEmpty { listOf("") }
    }

    /** "yes reply to rahul hi" -> "rahul hi" (answer to "Want to reply?"). */
    fun stripReplyWords(text: String): String =
        text.trim().replace(Regex("^((yes|yeah|yep|haan|ha|ok|okay) )?((reply|respond|answer) (back )?(to )?)?"), "").trim()

    /** "saying I'm late" -> "I'm late". */
    fun stripConnector(message: String): String =
        message.trim().replace(Regex("^(saying|that|with|ki|ke)\\s+", RegexOption.IGNORE_CASE), "").trim()

    /** Best replyable note for a spoken [name] alone (no message). */
    fun findByName(name: String, replyable: List<Note>): Note? =
        splitReply(name, replyable)?.takeIf { it.message.isEmpty() }?.note
            ?: replyable.map { n -> n to nameForms(n.title).maxOf { NameMatcher.score(NameMatcher.norm(name), it) } }
                .filter { it.second >= 0.75 }.maxByOrNull { it.second }?.first
}
