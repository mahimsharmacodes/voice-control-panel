package app.voicepanel.features.phonecontrol

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.net.Uri
import app.voicepanel.Prefs
import app.voicepanel.VoicePanelApp
import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.CommandRouter
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler
import app.voicepanel.core.Templates
import kotlinx.coroutines.delay

/**
 * User-defined voice shortcuts: one phrase runs several commands.
 * "create shortcut good night to turn on do not disturb and turn off the flashlight",
 * then just say "good night".
 *
 * Stored in the app's shared preferences under [KEY]. Kept in memory so that
 * [ShortcutRunHandler.match] stays pure and cheap.
 */
object ShortcutStore {
    const val KEY = "phonecontrol.shortcuts"
    private const val SEEDED = "phonecontrol.shortcuts_seeded"

    /** Example shortcut added on first run; the user can delete or replace it. */
    val DEFAULTS = linkedMapOf(
        "good night" to listOf("turn on do not disturb", "turn off the flashlight"),
    )

    @Volatile private var prefs: SharedPreferences? = null
    @Volatile var shortcuts: Map<String, List<String>> = emptyMap()
        private set

    fun init(context: Context) {
        val p = context.getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
        prefs = p
        if (!p.getBoolean(SEEDED, false)) {
            val current = PhoneParsing.decodeShortcuts(p.getString(KEY, null))
            DEFAULTS.forEach { (k, v) -> current.putIfAbsent(k, v) }
            p.edit().putString(KEY, PhoneParsing.encodeShortcuts(current)).putBoolean(SEEDED, true).apply()
        }
        shortcuts = PhoneParsing.decodeShortcuts(p.getString(KEY, null))
    }

    fun get(trigger: String): List<String>? = shortcuts[PhoneParsing.normalizeTrigger(trigger)]

    fun put(ctx: HandlerContext, trigger: String, actions: List<String>) = edit(ctx) {
        it[PhoneParsing.normalizeTrigger(trigger)] = actions
    }

    fun remove(ctx: HandlerContext, trigger: String): Boolean {
        val key = PhoneParsing.normalizeTrigger(trigger)
        if (key !in shortcuts) return false
        edit(ctx) { it.remove(key) }
        return true
    }

    private fun edit(ctx: HandlerContext, block: (LinkedHashMap<String, List<String>>) -> Unit) {
        val p = prefs ?: ctx.prefs.also { prefs = it }
        val map = PhoneParsing.decodeShortcuts(p.getString(KEY, null))
        block(map)
        p.edit().putString(KEY, PhoneParsing.encodeShortcuts(map)).apply()
        shortcuts = map
    }
}

/**
 * Loads [ShortcutStore] at app start (providers get a Context before anything else runs),
 * so shortcut phrases can be matched without I/O. Not exported; serves no data.
 */
class ShortcutsInitProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        context?.let { ShortcutStore.init(it.applicationContext) }
        return true
    }
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int = 0
}

private fun router(ctx: HandlerContext): CommandRouter? = (ctx.appContext as? VoicePanelApp)?.router

/** Say a shortcut's phrase ("good night") or "run good night". */
object ShortcutRunHandler : CommandHandler {
    override val id = "phonecontrol.shortcut_run"
    override val examples = listOf("good night")
    override val priority = 10 // the user's own phrases beat built-in ones on a tie

    private val explicit = Templates("(run|start|do|play) [(the|my)] {name} [(shortcut|routine)]", "{name} (shortcut|routine)")
    @Volatile private var depth = 0

    override fun match(command: Command): Match? {
        val all = ShortcutStore.shortcuts
        if (all.isEmpty()) return null
        val key = PhoneParsing.normalizeTrigger(command.text)
        if (key in all) return Match(1.0, mapOf("name" to key))
        val name = explicit.match(command.text)?.get("name") ?: return null
        val k = PhoneParsing.normalizeTrigger(name)
        return if (k in all) Match(1.0, mapOf("name" to k)) else null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val name = match["name"]!!
        val actions = ShortcutStore.get(name) ?: return CommandResult.Failure("There's no shortcut called $name.")
        val router = router(ctx) ?: return CommandResult.Failure("Shortcuts aren't available right now.")
        if (depth >= 3) return CommandResult.Failure("That shortcut calls itself, so I stopped.")
        depth++
        try {
            val said = mutableListOf<String>()
            for ((i, action) in actions.withIndex()) {
                if (i > 0) delay(300)
                val r = router.route(listOf(action))
                if (r is CommandResult.FollowUp) {
                    router.cancelPending()
                    said += "\"$action\" needs an answer, so I stopped there."
                    break
                }
                said += r.speech
            }
            return CommandResult.Success(said.joinToString(" "))
        } finally {
            depth--
        }
    }
}

/**
 * "create shortcut good night to turn on silent mode and turn off wifi",
 * "when I say good night turn on do not disturb", or "add a shortcut" and answer the questions.
 */
object ShortcutCreateHandler : TemplateHandler(
    "(create|add|make|set up|setup|save) [(a|my|new|a new)] (shortcut|routine|custom command|voice shortcut) [(called|named|for)] {name} (to|that will|which will|that|which) {actions}",
    "when i say {name} (then|you should|do|please) {actions}",
    "(create|add|make|set up|setup|save) [(a|my|new|a new)] (shortcut|routine|custom command|voice shortcut) [(called|named|for)] {name}",
    "(create|add|make|set up|setup|save) [(a|my|new|a new)] (shortcut|routine|custom command|voice shortcut)",
    "(new) (shortcut|routine)",
) {
    override val id = "phonecontrol.shortcut_create"
    override val examples = listOf("create shortcut good night to turn on do not disturb and turn off wifi")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val name = match["name"]
        val actions = match["actions"]
        return when {
            name == null -> CommandResult.FollowUp("What phrase should start the shortcut?") { a, c ->
                askActions(a.text, c)
            }
            actions == null -> askActions(name, ctx)
            else -> save(name, PhoneParsing.splitActions(actions), ctx)
        }
    }

    private fun askActions(name: String, ctx: HandlerContext): CommandResult =
        CommandResult.FollowUp("What should \"$name\" do? Say the commands, with \"and\" between them.") { a, c ->
            save(name, PhoneParsing.splitActions(a.text), c)
        }

    private fun save(rawName: String, actions: List<String>, ctx: HandlerContext): CommandResult {
        val name = PhoneParsing.normalizeTrigger(rawName)
        if (name.isEmpty() || actions.isEmpty()) return CommandResult.Failure("I didn't get the shortcut. Please try again.")
        if (actions.any { PhoneParsing.normalizeTrigger(it) == name })
            return CommandResult.Failure("A shortcut can't run itself.")
        val router = router(ctx)
        val unknown = if (router == null) emptyList() else actions.filter { a ->
            val ch = router.choose(listOf(a))
            ch == null || ch.score < CommandRouter.MIN_SCORE
        }
        if (unknown.isNotEmpty()) {
            return CommandResult.Failure(
                "I don't understand \"${unknown.first()}\", so I didn't save it. Try again with commands I know."
            )
        }
        ShortcutStore.put(ctx, name, actions)
        return CommandResult.Success(
            "Saved. When you say \"$name\" I'll ${actions.joinToString(", then ")}.",
            "Shortcut \"$name\":\n" + actions.joinToString("\n") { "  • $it" },
        )
    }
}

/** "delete shortcut good night". */
object ShortcutDeleteHandler : TemplateHandler(
    "(delete|remove|forget|erase) [(the|my)] (shortcut|routine|custom command) [(called|named)] {name}",
    "(delete|remove|forget|erase) [(the|my)] {name} (shortcut|routine)",
) {
    override val id = "phonecontrol.shortcut_delete"
    override val examples = listOf("delete shortcut good night")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val name = match["name"]!!
        return if (ShortcutStore.remove(ctx, name)) CommandResult.Success("Deleted the shortcut $name.")
        else CommandResult.Failure("There's no shortcut called $name.")
    }
}

/** "list my shortcuts". */
object ShortcutListHandler : TemplateHandler(
    "(list|show|tell me|read) [(me|my|the|all)] [(my|the)] (shortcuts|routines|custom commands)",
    "what (shortcuts|routines|custom commands) (do i have|are there|have i made|did i make)",
    "(my|all) (shortcuts|routines)",
) {
    override val id = "phonecontrol.shortcut_list"
    override val examples = listOf("list my shortcuts")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val all = ShortcutStore.shortcuts
        if (all.isEmpty()) return CommandResult.Success("You have no shortcuts yet. Say \"create a shortcut\" to make one.")
        val spoken = "Your shortcuts: " + all.keys.joinToString(", ") + "."
        val shown = all.entries.joinToString("\n\n") { (k, v) -> "\"$k\"\n" + v.joinToString("\n") { "  • $it" } }
        return CommandResult.Success(spoken, shown)
    }
}
