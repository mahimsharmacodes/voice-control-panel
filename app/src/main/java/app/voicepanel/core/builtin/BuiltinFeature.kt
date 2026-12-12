package app.voicepanel.core.builtin

import app.voicepanel.FeatureRegistry
import app.voicepanel.Prefs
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
    override fun handlers(): List<CommandHandler> = listOf(HelpHandler, TimeHandler, DateHandler, LanguageHandler, OfflineSpeechHandler)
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

/** Recognizer language: Indian English, Hindi, or the phone's default. Applies from the next tap. */
object LanguageHandler : TemplateHandler(
    "(set|change|switch) [the] (language|voice language) to {lang}",
    "(use|speak|listen in|listen to) {lang} [language]",
    "{lang} (mein|me) (bolo|suno|baat karo)",
    "language {lang}",
) {
    override val id = "builtin.language"
    override val examples = listOf("set language to Hindi", "set language to English")

    private val tags = mapOf(
        "hindi" to "hi-IN", "hinglish" to "hi-IN",
        "english" to "en-IN", "indian english" to "en-IN",
        "default" to "", "phone default" to "", "system" to "", "auto" to "",
    )

    override fun match(command: Command): Match? =
        super.match(command)?.takeIf { it["lang"]?.removeSuffix(" language") in tags }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val lang = match["lang"]!!.removeSuffix(" language")
        ctx.prefs.edit().putString(Prefs.LANGUAGE, tags[lang]).apply()
        return CommandResult.Success(
            if (tags[lang].isNullOrEmpty()) "Okay, I'll use the phone's language from the next command."
            else "Okay, I'll listen in ${if (lang == "hinglish") "Hindi" else lang.replaceFirstChar { it.uppercase() }} from the next command."
        )
    }
}

/** Ask the recognizer to stay on the phone (faster on slow networks, works offline once the language pack is downloaded). */
object OfflineSpeechHandler : TemplateHandler(
    "(turn|switch) {state} offline (recognition|listening|speech|voice|mode)",
    "offline (recognition|listening|speech|voice|mode) {state}",
    "(use|prefer) offline (recognition|listening|speech|voice)",
) {
    override val id = "builtin.offline"
    override val examples = listOf("offline recognition on")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val on = when (match["state"]) {
            null, "on", "enable", "chalu" -> true
            "off", "disable", "band" -> false
            else -> return CommandResult.Failure("Say offline recognition on, or off.")
        }
        ctx.prefs.edit().putBoolean(Prefs.PREFER_OFFLINE, on).apply()
        return CommandResult.Success(
            if (on) "Offline recognition on. If I stop understanding you, download the offline speech pack for your language in the phone's voice input settings."
            else "Offline recognition off."
        )
    }
}
