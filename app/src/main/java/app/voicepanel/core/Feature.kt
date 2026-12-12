package app.voicepanel.core

/**
 * A feature = a folder under `features/` that owns one Feature object plus its handlers.
 * Parallel work stays conflict-free because each feature only edits its own folder.
 */
interface Feature {
    val name: String
    fun handlers(): List<CommandHandler>
}
