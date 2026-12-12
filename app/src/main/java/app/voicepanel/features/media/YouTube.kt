package app.voicepanel.features.media

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import app.voicepanel.BuildConfig
import app.voicepanel.accessibility.Selector
import app.voicepanel.accessibility.UiAutomator
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.features.media.YouTubeApi.YOUTUBE_PACKAGE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** What the last YouTube command found, so "play the second one" works. In memory only. */
object MediaState {
    @Volatile var lastQuery: String? = null
    /** Results from the Data API, best first. Empty when the search page fallback was used. */
    @Volatile var lastResults: List<YouTubeApi.Video> = emptyList()
    /** 1-based position of the video playing from [lastResults] / the results page. */
    @Volatile var lastIndex: Int = 0
}

/** The free YouTube Data API v3 (search.list). The key comes from the user. */
object YouTubeClient {
    private const val TAG = "YouTubeClient"
    const val PREF_KEY = "media.youtube_api_key"

    /** Key set by voice/typed command, else the build-time BuildConfig key; null when neither. */
    fun apiKey(ctx: HandlerContext): String? =
        ctx.prefs.getString(PREF_KEY, null)?.takeIf { it.isNotBlank() }
            ?: BuildConfig.YOUTUBE_API_KEY.takeIf { it.isNotBlank() }

    sealed class Result {
        data class Ok(val videos: List<YouTubeApi.Video>) : Result()
        data class Error(val reason: String) : Result()
    }

    suspend fun search(ctx: HandlerContext, query: String, key: String): Result = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(YouTubeApi.searchUrl(query, key)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 8000
                // Lets keys restricted to "Android apps" work (package + signing cert SHA-1).
                setRequestProperty("X-Android-Package", ctx.appContext.packageName)
                certSha1(ctx.appContext)?.let { setRequestProperty("X-Android-Cert", it) }
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                Log.w(TAG, "search HTTP $code: ${body.take(300)}")
                return@withContext Result.Error(YouTubeApi.errorReason(body) ?: "YouTube search failed ($code)")
            }
            Result.Ok(YouTubeApi.parseSearch(body))
        } catch (e: Exception) {
            Log.w(TAG, "search failed", e)
            Result.Error("I couldn't reach YouTube")
        } finally {
            conn?.disconnect()
        }
    }

    private fun certSha1(context: Context): String? = try {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = info.signingInfo?.apkContentsSigners?.firstOrNull()
        sig?.let { s ->
            MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02X".format(it) }
        }
    } catch (e: Exception) {
        null
    }
}

/** Opening videos and driving the YouTube results page. */
object YouTubeOpener {
    private const val TAG = "YouTubeOpener"

    /** Labels on YouTube result cards ("... - play video"), plus Hindi. Tap by label, never position. */
    private val resultCardLabels = listOf("play video", "वीडियो चलाएं", "वीडियो चलाएँ")
    /** Text on a result's metadata line, used if the cards have no description. */
    private val viewsLabels = listOf(" views", " व्यू", " बार देखा")

    /** Open [video] in the YouTube app (falls back to any app that opens YouTube links). */
    fun openVideo(ctx: HandlerContext, video: YouTubeApi.Video): Boolean =
        ctx.launch(Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:${video.id}")).setPackage(YOUTUBE_PACKAGE)) ||
            ctx.launchUri(YouTubeApi.watchUrl(video.id), YOUTUBE_PACKAGE) ||
            ctx.launchUri(YouTubeApi.watchUrl(video.id))

    /** Open the results page for [query] in the YouTube app (or the browser if it isn't installed). */
    fun openResults(ctx: HandlerContext, query: String): Boolean {
        val url = YouTubeApi.resultsPageUrl(query)
        return ctx.launchUri(url, YOUTUBE_PACKAGE) || ctx.launchUri(url)
    }

    /**
     * Plays result number [n] (1-based) of [query] by opening the results page and tapping it.
     * If the results page for the same search is already on screen, taps there without reopening.
     */
    suspend fun playFromResultsPage(ctx: HandlerContext, query: String, n: Int, reopen: Boolean = true): CommandResult {
        val automator = ctx.automator
        if (reopen || automator == null || automator.currentPackage() != YOUTUBE_PACKAGE) {
            if (!openResults(ctx, query)) return CommandResult.Failure("I couldn't open YouTube.")
        }
        MediaState.lastQuery = query
        MediaState.lastResults = emptyList()
        if (automator == null) {
            return CommandResult.Success(
                "Here are YouTube results for $query. Turn on screen control in Accessibility settings " +
                    "and I'll start the video for you next time.",
            )
        }
        if (!automator.waitForPackage(YOUTUBE_PACKAGE, 8000)) {
            return CommandResult.Success("Here are the results for $query. Tap a video to play it.")
        }
        if (tapResult(automator, n)) {
            MediaState.lastIndex = n
            return CommandResult.Success("Playing ${resultName(n)} for $query on YouTube.")
        }
        return CommandResult.Failure(
            "I opened the results for $query but couldn't find video number $n to tap. Tap it yourself.",
        )
    }

    private suspend fun tapResult(automator: UiAutomator, n: Int): Boolean {
        // 1) Result cards by their description label. Wait for the list to load first.
        val cards = Selector(anyText = resultCardLabels)
        val metaLine = Selector(anyText = viewsLabels)
        automator.waitForAny(cards, metaLine, timeoutMs = 10000) ?: run {
            Log.w(TAG, "no results visible")
            return n == 1 && ocrFirst(automator)
        }
        for (selector in listOf(cards, metaLine)) {
            val node = nthUnique(automator, selector, n)
            if (node != null) {
                if (automator.click(node)) return true
            }
        }
        // 2) OCR on the views line (only meaningful for the first result).
        return n == 1 && ocrFirst(automator)
    }

    private suspend fun ocrFirst(automator: UiAutomator): Boolean =
        viewsLabels.any { automator.clickByOcr(it.trim()) }

    /** The [n]th distinct, non-ad match of [selector], scrolling a little if the list is short. */
    private suspend fun nthUnique(automator: UiAutomator, selector: Selector, n: Int): AccessibilityNodeInfo? {
        val seen = LinkedHashMap<String, AccessibilityNodeInfo>()
        repeat(4) { attempt ->
            for (node in automator.findAll(selector, limit = 40)) {
                val label = (node.contentDescription ?: node.text)?.toString().orEmpty()
                if (isAd(label)) continue
                seen[label] = node // keeps first-seen order, refreshes the node reference
                if (seen.size >= n) {
                    // After scrolling, older entries may be off screen; the nth seen is still the nth result.
                    return seen.values.elementAt(n - 1)
                }
            }
            if (attempt < 3 && !automator.scroll(true)) return null
            delay(400)
        }
        return null
    }

    private fun isAd(label: String): Boolean {
        val l = label.lowercase()
        return l.contains("sponsored") || l.startsWith("ad ") || l.contains(" - ad -") || l.contains("प्रायोजित")
    }

    /** "the second result" / "result 7". */
    fun resultName(n: Int): String = when (n) {
        1 -> "the first result"
        2 -> "the second result"
        3 -> "the third result"
        4 -> "the fourth result"
        5 -> "the fifth result"
        else -> "result $n"
    }
}
