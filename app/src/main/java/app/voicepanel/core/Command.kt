package app.voicepanel.core

/**
 * One spoken (or typed) command.
 *
 * @param raw what the recognizer returned, untouched.
 * @param text normalized form (lowercase, no punctuation, filler words removed). Match on this.
 * @param alternatives every normalized alternative the recognizer offered, best first.
 */
data class Command(
    val raw: String,
    val text: String,
    val alternatives: List<String> = listOf(text),
)
