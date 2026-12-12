package app.voicepanel.features.phonecontrol

import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.NameMatcher
import app.voicepanel.core.Templates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "open instagram", "launch the calculator app", "spotify kholo".
 * Catch-all, so it matches with confidence 0.7 and specific handlers ("open camera",
 * "open whatsapp chat with ...") win.
 */
object OpenAppHandler : CommandHandler {
    override val id = "phonecontrol.open_app"
    override val examples = listOf("open Instagram", "launch calculator")

    private val templates = Templates(
        "(open|launch|start|run|show) [the] {app}",
        "(go to|switch to) [the] {app} app",
        "{app} (kholo|khol do|open karo|chalao|chalu karo)",
    )

    /** Words that mean the request is for something more specific than an app. */
    private val NOT_APPS = Regex("\\b(on|with|to|for|chat|message|video|song|settings for)\\b")

    override fun match(command: Command): Match? {
        val slots = templates.match(command.text) ?: return null
        val app = slots["app"] ?: return null
        if (app.split(' ').size > 4) return null
        // "open camera" etc. are handled elsewhere at full confidence; stay low so they win.
        val conf = if (NOT_APPS.containsMatchIn(app)) 0.55 else 0.7
        return Match(conf, slots)
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val name = match["app"]!!
        val apps = withContext(Dispatchers.IO) { installedApps(ctx) }
        val ranked = AppMatcher.rank(name, apps)
        if (ranked.isEmpty()) return CommandResult.Failure("I couldn't find an app called $name.")
        if (AppMatcher.isAmbiguous(ranked)) {
            val options = ranked.take(3).map { it.app }.distinctBy { it.packageName }
            return CommandResult.FollowUp(
                "Which one? " + options.joinToString(", or ") { it.label } + "?"
            ) { answer, c ->
                val pick = AppMatcher.rank(answer.text, options, minScore = 0.5).firstOrNull()?.app
                    ?: options.firstOrNull { NameMatcher.norm(answer.text).let { a -> a == "first" || a == "first one" } }
                if (pick == null) CommandResult.Failure("Sorry, I didn't get that.") else open(pick, c)
            }
        }
        return open(ranked.first().app, ctx)
    }

    fun open(app: AppEntry, ctx: HandlerContext): CommandResult {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.packageName, app.className))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return if (ctx.launch(intent) || ctx.launchPackage(app.packageName))
            CommandResult.Success("Opening ${app.label}.")
        else CommandResult.Failure("I couldn't open ${app.label}.")
    }

    // Launcher list, cached briefly so repeated commands stay fast on slow phones.
    @Volatile private var cache: List<AppEntry>? = null
    @Volatile private var cacheAt = 0L
    private const val CACHE_MS = 5 * 60 * 1000L

    /** All launchable apps (blocking: call on Dispatchers.IO). */
    fun installedApps(ctx: HandlerContext): List<AppEntry> {
        val now = SystemClock.elapsedRealtime()
        cache?.let { if (now - cacheAt < CACHE_MS) return it }
        val pm = ctx.appContext.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = pm.queryIntentActivities(main, 0)
            .filter { it.activityInfo.packageName != ctx.appContext.packageName }
            .map {
                AppEntry(
                    it.loadLabel(pm)?.toString() ?: it.activityInfo.packageName,
                    it.activityInfo.packageName,
                    it.activityInfo.name,
                )
            }
        cache = list
        cacheAt = now
        return list
    }
}
