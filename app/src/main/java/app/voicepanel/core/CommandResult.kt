package app.voicepanel.core

/** What a handler returns. [speech] is read aloud; [display] is shown on screen (defaults to speech). */
sealed class CommandResult {
    abstract val speech: String
    open val display: String get() = speech

    data class Success(override val speech: String, val shown: String? = null) : CommandResult() {
        override val display: String get() = shown ?: speech
    }

    data class Failure(override val speech: String, val shown: String? = null) : CommandResult() {
        override val display: String get() = shown ?: speech
    }

    /**
     * Ask the user something and wait for the answer. The app speaks [speech], then
     * starts listening again automatically; the next command goes to [onAnswer]
     * instead of the normal handlers. Saying "cancel" / "stop" / "never mind" aborts.
     *
     * Example: "Which John? John Smith or John Doe?"
     */
    class FollowUp(
        override val speech: String,
        val onAnswer: suspend (answer: Command, ctx: HandlerContext) -> CommandResult,
    ) : CommandResult()
}
