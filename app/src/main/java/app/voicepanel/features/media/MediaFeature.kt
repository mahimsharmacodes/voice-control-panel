package app.voicepanel.features.media

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * YouTube and media: play a video directly (YouTube Data API -> video id -> deep link), music play/pause/next, volume.
 *
 * Owned by the "YouTube & media" work. Put every handler and helper for this feature in this
 * folder (features/media/) and list the handlers below. See README "Adding a handler".
 */
object MediaFeature : Feature {
    override val name = "YouTube & media"
    override fun handlers(): List<CommandHandler> = listOf(
        PlayOnYouTubeHandler,
        SearchYouTubeHandler,
        PlayNthResultHandler,
        MediaControlHandler,
        VolumeHandler,
        YouTubeKeyHandler,
        PlayAnythingHandler,
    )
}
