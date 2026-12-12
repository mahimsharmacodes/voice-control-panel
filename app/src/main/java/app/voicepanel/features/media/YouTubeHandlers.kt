package app.voicepanel.features.media

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler
import app.voicepanel.core.Templates

/** Shared by the play handlers: API first (direct video id), results page + tap as fallback. */
internal suspend fun playOnYouTube(query: String, n: Int, ctx: HandlerContext): CommandResult {
    val key = YouTubeClient.apiKey(ctx)
    var apiProblem: String? = null
    if (key != null) {
        when (val r = YouTubeClient.search(ctx, query, key)) {
            is YouTubeClient.Result.Ok -> {
                if (r.videos.isEmpty()) return CommandResult.Failure("I couldn't find any YouTube video for $query.")
                val video = r.videos.getOrNull(n - 1)
                    ?: return CommandResult.Failure("There are only ${r.videos.size} results for $query.")
                MediaState.lastQuery = query
                MediaState.lastResults = r.videos
                MediaState.lastIndex = n
                return if (YouTubeOpener.openVideo(ctx, video)) {
                    CommandResult.Success("Playing ${video.title.ifBlank { query }} on YouTube.")
                } else {
                    CommandResult.Failure("I found the video but couldn't open YouTube.")
                }
            }
            is YouTubeClient.Result.Error -> apiProblem = r.reason
        }
    }
    val result = YouTubeOpener.playFromResultsPage(ctx, query, n)
    // Say why the direct route wasn't used, on screen only (keeps the spoken reply short).
    return if (apiProblem != null && result is CommandResult.Success) {
        CommandResult.Success(result.speech, result.display + "\n(YouTube API not used: $apiProblem.)")
    } else result
}

/** True for words that mean "the media", so "play music" goes to the media key handler instead. */
internal fun isGenericMediaWord(q: String): Boolean = q in setOf(
    "music", "song", "songs", "the music", "the song", "it", "video", "the video", "media", "something",
    "gaana", "gana", "gaane", "gane", "kuch", "kuchh", "audio", "playback",
)

/**
 * "play lofi on youtube", "watch cat videos on youtube", "youtube par arijit ke gaane chalao".
 * Opens the top video directly when a YouTube API key is set; otherwise taps the first result.
 */
object PlayOnYouTubeHandler : TemplateHandler(
    "(play|watch|put on|start|open) {query} (on|in|from|using) youtube",
    "(play|watch|put on|start) {query} video (on|in|from) youtube",
    "youtube (par|pe|pr|mein|me) {query} (chalao|lagao|bajao|play karo|chala do|laga do|dikhao)",
    "{query} youtube (par|pe|pr|mein|me) (chalao|lagao|bajao|play karo|chala do|laga do|dikhao)",
    "youtube (play|chalao) {query}",
) {
    override val id = "media.youtube.play"
    override val examples = listOf("play lofi on YouTube", "play the second one")

    override fun match(command: Command): Match? {
        val m = super.match(command) ?: return null
        val q = m["query"] ?: return null
        if (q.startsWith("youtube")) return null // "open youtube on ..." etc.
        return m
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        playOnYouTube(match["query"]!!, 1, ctx)
}

/**
 * Catch-all "play {something}" (no app named) -> YouTube, at lower confidence so specific
 * handlers ("play music", "play the next song", other apps) win.
 */
object PlayAnythingHandler : CommandHandler {
    private val templates = Templates(
        "(play|bajao) {query}",
        // Only "play" verbs: "chalao/lagao" also mean "turn on/set" (torch chalao, alarm lagao).
        "{query} (bajao|play karo|baja do)",
    )
    override val id = "media.youtube.play_any"

    override fun match(command: Command): Match? {
        val slots = templates.match(command.text) ?: return null
        val q = slots["query"] ?: return null
        if (isGenericMediaWord(q)) return null
        // "play X on spotify", "play music in the car": an app or place is named; leave it to others.
        if (Regex("\\b(on|in|from|using|par|pe|mein)\\b").containsMatchIn(q)) return null
        if (Ordinals.parse(q.removePrefix("the ").removeSuffix(" one")) != null) return null
        return Match(0.7, slots)
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        playOnYouTube(match["query"]!!, 1, ctx)
}

/** "search cat videos on youtube": show the results page, don't play. "Play the second one" can follow. */
object SearchYouTubeHandler : TemplateHandler(
    "(search|find|look up|show|show me) [for] {query} (on|in) youtube",
    "(search|find) youtube for {query}",
    "youtube (par|pe|pr|mein|me) {query} (search karo|dhundo|dhoondo|khojo)",
    "{query} youtube (par|pe|pr|mein|me) (search karo|dhundo|dhoondo|khojo)",
) {
    override val id = "media.youtube.search"
    override val examples = listOf("search cooking videos on YouTube")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val query = match["query"]!!
        if (!YouTubeOpener.openResults(ctx, query)) return CommandResult.Failure("I couldn't open YouTube.")
        MediaState.lastQuery = query
        MediaState.lastResults = emptyList()
        MediaState.lastIndex = 0
        return CommandResult.Success("Here are YouTube results for $query. Say play the first one, or the second one.")
    }
}

/**
 * "play the second one", "second video", "play number 3", "doosra wala chalao", "play the next one".
 * Uses the last YouTube search. "next one" with no search falls back to the media Next key.
 */
object PlayNthResultHandler : CommandHandler {
    private val templates = Templates(
        "[(play|open|start|watch)] [the] {n} (one|video|result|song|clip|link)",
        "[(play|open|start|watch)] [the] (video|result|song) [number] {n}",
        "[(play|open|start|watch)] number {n}",
        "{n} (wala|vala|waala|vaala|video|one) [(chalao|lagao|play karo|kholo|bajao|chala do|laga do)]",
        "(play|open) {n}",
    )
    private val nextTemplates = Templates(
        "[(play|open|start)] [the] next (one|result|video in the list)",
        "[play] another one",
        "(agla|agli|agle) (wala|vala|waala|video) [(chalao|lagao|play karo)]",
    )

    override val id = "media.youtube.nth"
    override val priority = 1

    override fun match(command: Command): Match? {
        if (nextTemplates.match(command.text) != null) return Match(1.0, mapOf("n" to "next"))
        val slots = templates.match(command.text) ?: return null
        val n = Ordinals.parse(slots["n"] ?: return null) ?: return null
        return Match(1.0, mapOf("n" to n.toString()))
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val query = MediaState.lastQuery
        val n = match["n"]!!.toIntOrNull() ?: (MediaState.lastIndex + 1)
        if (query == null) {
            if (match["n"] == "next") return MediaKeys.send(ctx, MediaKeys.Action.NEXT)
            return CommandResult.Failure("Ask me to play or search something on YouTube first.")
        }
        val results = MediaState.lastResults
        if (results.isNotEmpty()) {
            val video = results.getOrNull(n - 1)
                ?: return CommandResult.Failure("I only have ${results.size} results for $query.")
            MediaState.lastIndex = n
            return if (YouTubeOpener.openVideo(ctx, video)) {
                CommandResult.Success("Playing ${video.title.ifBlank { YouTubeOpener.resultName(n) }}.")
            } else CommandResult.Failure("I couldn't open YouTube.")
        }
        // Results page route: the page is still on screen after a "search ... on youtube".
        val reopen = MediaState.lastIndex > 0 // a video is playing; the results page is gone
        return YouTubeOpener.playFromResultsPage(ctx, query, n, reopen)
    }
}

/**
 * Typed (or spoken) "set youtube key AIza...": stores the user's own free Data API key.
 * Typing it in the app's text box is easiest. The key is read from the raw text so case is kept.
 * "remove youtube key" deletes it.
 */
object YouTubeKeyHandler : CommandHandler {
    private val setTemplates = Templates(
        "(set|save|use|add|update) [my] [the] youtube [(api|data api)] key {key}",
        "youtube [api] key {key}",
    )
    private val removeTemplates = Templates(
        "(remove|delete|clear|forget) [my] [the] youtube [api] key",
    )
    private val statusTemplates = Templates(
        "(is|do i have) [a] [my] [the] youtube [api] key [set]",
        "youtube [api] key status",
    )

    override val id = "media.youtube.key"

    override fun match(command: Command): Match? = when {
        removeTemplates.match(command.text) != null -> Match(1.0, mapOf("op" to "remove"))
        statusTemplates.match(command.text) != null -> Match(1.0, mapOf("op" to "status"))
        setTemplates.match(command.text) != null -> Match(1.0, mapOf("op" to "set"))
        else -> null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        when (match["op"]) {
            "remove" -> {
                ctx.prefs.edit().remove(YouTubeClient.PREF_KEY).apply()
                CommandResult.Success("Removed your YouTube key.")
            }
            "status" -> CommandResult.Success(
                if (YouTubeClient.apiKey(ctx) != null) "Yes, a YouTube API key is set."
                else "No YouTube API key is set. I'll use the search page instead.",
            )
            else -> {
                val key = YouTubeApi.extractKey(command.raw)
                    ?: return CommandResult.Failure(
                        "That doesn't look like an API key. Type: set youtube key, then paste the key.",
                    )
                ctx.prefs.edit().putString(YouTubeClient.PREF_KEY, key).apply()
                CommandResult.Success("Saved your YouTube key.", "Saved YouTube API key ending in ${key.takeLast(4)}.")
            }
        }
}
