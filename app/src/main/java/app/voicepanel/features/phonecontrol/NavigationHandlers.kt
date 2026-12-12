package app.voicepanel.features.phonecontrol

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler
import app.voicepanel.core.Templates

/** Home screen, recent apps, notification shade, quick settings, lock, power menu. */
object SystemNavHandler : TemplateHandler(
    "(go|go back) [to] [the] home [screen]",
    "(go to|open|show) [the] home screen",
    "home screen",
    "(show|open) [the] (recent apps|recents|recent|app switcher|multitasking)",
    "recent apps",
    "(open|pull down|expand|show) [the] (notification panel|notification shade|notification bar|status bar)",
    "(open|pull down|expand|show) [the] quick settings [panel]",
    "lock [the] (phone|screen|device|mobile)",
    "(phone|screen|mobile) lock (karo|kar do)",
    "(open|show) [the] power (menu|options|button menu)",
    "power menu",
) {
    override val id = "phonecontrol.system_nav"
    override val examples = listOf("go home", "lock the phone", "open quick settings")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val a = ctx.requireAutomator()
        val t = command.text
        val (ok, said) = when {
            Regex("\\block\\b").containsMatchIn(t) -> a.lockScreen() to "Locked."
            Regex("\\bpower\\b").containsMatchIn(t) -> a.powerDialog() to "Power menu."
            Regex("\\bquick settings\\b").containsMatchIn(t) -> a.openQuickSettings() to "Quick settings."
            Regex("\\b(notification|status bar)\\b").containsMatchIn(t) -> a.openNotifications() to "Notifications."
            Regex("\\b(recent|recents|switcher|multitasking)\\b").containsMatchIn(t) -> a.recents() to "Recent apps."
            else -> a.home() to "Home."
        }
        return if (ok) CommandResult.Success(said) else CommandResult.Failure("That didn't work on this phone.")
    }
}

/** "search for cheap flights", "google weather tomorrow", "look up python lists". */
object WebSearchHandler : CommandHandler {
    override val id = "phonecontrol.web_search"
    override val examples = listOf("search for weather tomorrow", "google best biryani near me")

    /** Explicitly web: full confidence. */
    private val explicit = Templates(
        "google [(for|about)] {query}",
        "(search|look up|find) {query} on (google|the web|the internet|internet|web|chrome)",
        "(search|look up) (google|the web|the internet|internet|web) for {query}",
        "(do a|make a) [(web|google)] search (for|about|on) {query}",
        "{query} (google karo|google par search karo|search karo)",
    )

    /** Generic phrasing other features may also claim ("search lofi on youtube"). */
    private val generic = Templates(
        "(search|look up|search for|look for) {query}",
        "(what|who|where|when|why|how) (is|are|was|were|does|do|did) {query}",
    )

    private val OTHER_TARGETS = Regex(
        "\\b(on|in) (youtube|whatsapp|spotify|amazon|flipkart|play store|maps|instagram|contacts|settings)$"
    )

    override fun match(command: Command): Match? {
        explicit.match(command.text)?.let { return Match(1.0, it) }
        val g = generic.match(command.text) ?: return null
        if (OTHER_TARGETS.containsMatchIn(command.text)) return null
        val isQuestion = !Regex("^(search|look)").containsMatchIn(command.text)
        // Questions are a last resort ("what is the time" belongs to the time handler).
        val query = if (isQuestion) command.text else g["query"]!!
        return Match(if (isQuestion) 0.55 else 0.75, mapOf("query" to query))
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val q = match["query"]!!
        val ok = ctx.launch(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)) ||
            ctx.launchUri("https://www.google.com/search?q=" + Uri.encode(q))
        return if (ok) CommandResult.Success("Searching for $q.") else CommandResult.Failure("I couldn't open a browser.")
    }
}

/** "navigate to India Gate", "directions to the airport", "show Connaught Place on the map". */
object NavigateHandler : TemplateHandler(
    "(navigate|drive|directions|route|take me|guide me) to {place}",
    "(get|show|give) [me] [the] (directions|route|way) to {place}",
    "how (do i|to|can i) (get|go|reach) to {place}",
    "how (do i|to|can i) (get|reach) {place}",
    "(walk|walking directions|walking route) to {place}",
    "(cycle|bike|ride|cycling directions) to {place}",
    "start navigation to {place}",
    "(take me|drive me|navigate) home",
    "(show|find|locate|search) {place} on [the] (map|maps|google maps)",
    "where is {place} on [the] (map|maps)",
    "{place} (ka|ki) (rasta|raasta|direction) (dikhao|batao)",
    "{place} (le chalo|jana hai)",
) {
    override val id = "phonecontrol.navigate"
    override val examples = listOf("navigate to the airport", "show India Gate on the map")

    private const val MAPS = "com.google.android.apps.maps"

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val place = match["place"] ?: "home"
        val t = command.text
        val showOnly = Regex("\\b(map|maps)$").containsMatchIn(t)
        val q = Uri.encode(place)
        if (showOnly) {
            val ok = ctx.launchUri("geo:0,0?q=$q") || ctx.launchUri("https://www.google.com/maps/search/?api=1&query=$q")
            return if (ok) CommandResult.Success("Showing $place on the map.") else CommandResult.Failure("I couldn't open maps.")
        }
        val mode = when {
            Regex("\\b(walk|walking)\\b").containsMatchIn(t) -> "w"
            Regex("\\b(cycle|bike|cycling|ride)\\b").containsMatchIn(t) -> "b"
            else -> "d"
        }
        val ok = (ctx.isInstalled(MAPS) && ctx.launchUri("google.navigation:q=$q&mode=$mode", MAPS)) ||
            ctx.launchUri("google.navigation:q=$q&mode=$mode") ||
            ctx.launchUri("geo:0,0?q=$q") ||
            ctx.launchUri("https://www.google.com/maps/dir/?api=1&destination=$q")
        return if (ok) CommandResult.Success("Starting directions to $place.") else CommandResult.Failure("I couldn't open maps.")
    }
}
