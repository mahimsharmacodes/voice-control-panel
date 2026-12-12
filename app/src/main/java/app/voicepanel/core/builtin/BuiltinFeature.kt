package app.voicepanel.core.builtin

import app.voicepanel.FeatureRegistry
import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.Feature
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small always-available commands. Also a reference for writing handlers. */
object BuiltinFeature : Feature {
    override val name = "Basics"
    override fun handlers(): List<CommandHandler> = listOf(HelpHandler, TimeHandler, DateHandler)
}

object HelpHandler : TemplateHandler(
    "help",
    "what can you do",
    "what (commands|things) can i (say|use)",
    "(list|show) [all] commands",
) {
    override val id = "builtin.help"
    override val examples = listOf("what can you do")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val features = FeatureRegistry.features
            .map { f -> f.name to f.handlers().flatMap { it.examples }.take(3) }
            .filter { it.second.isNotEmpty() }
        val spoken = "You can say things like: " +
            features.flatMap { it.second.take(1) }.joinToString(", ") + "."
        val shown = features.joinToString("\n\n") { (name, ex) ->
            name + "\n" + ex.joinToString("\n") { "  • $it" }
        }
        return CommandResult.Success(spoken, shown)
    }
}

object TimeHandler : TemplateHandler(
    "[what is] [the] time",
    "what time is it [now]",
    "(tell me|say) the time",
    "time kya hai",
    "kitne baje hain",
) {
    override val id = "builtin.time"
    override val examples = listOf("what time is it")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val t = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        return CommandResult.Success("It's $t.")
    }
}

object DateHandler : TemplateHandler(
    "[what is] [the] (date|day) [today]",
    "what (day|date) is it [today]",
    "what is today",
    "aaj kya (date|tarikh) hai",
) {
    override val id = "builtin.date"
    override val examples = listOf("what's the date")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val d = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
        return CommandResult.Success("Today is $d.")
    }
}
