package app.voicepanel.core

/**
 * A pluggable command handler. Every feature implements one or more of these.
 *
 * The router calls [match] on every handler for every recognizer alternative, so
 * [match] must be cheap and synchronous (just text matching, no I/O). The handler
 * with the highest [Match.confidence] wins and its [execute] runs.
 */
interface CommandHandler {
    /** Stable id, e.g. "calls.dial". Used in logs. */
    val id: String

    /** A few example phrases, shown and spoken by "help". */
    val examples: List<String> get() = emptyList()

    /** Breaks ties between equal-confidence matches; higher wins. */
    val priority: Int get() = 0

    /** Return a [Match] if this handler understands [command], else null. */
    fun match(command: Command): Match?

    /** Do the thing. Runs on the main thread; switch to Dispatchers.IO for blocking work. */
    suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult
}

/**
 * @param confidence 0.0..1.0. Use 1.0 for an exact template match, lower for fuzzy guesses.
 * @param slots values captured from the template, e.g. {"name" to "mom"}.
 */
data class Match(
    val confidence: Double = 1.0,
    val slots: Map<String, String> = emptyMap(),
) {
    operator fun get(slot: String): String? = slots[slot]
}

/**
 * Convenience base class for the common case: a list of [Templates] where any match is
 * a full-confidence match.
 */
abstract class TemplateHandler(vararg patterns: String) : CommandHandler {
    protected val templates = Templates(*patterns)
    override fun match(command: Command): Match? =
        templates.match(command.text)?.let { Match(1.0, it) }
}
