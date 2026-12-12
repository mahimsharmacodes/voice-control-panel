package app.voicepanel.features.phonecontrol

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * Phone controls and apps: open any installed app by name, camera, screenshot, flashlight,
 * ringer/alarm volume, silent/vibrate/DND, battery, brightness, Wi-Fi/Bluetooth/data/
 * airplane/location toggles, home/recents/lock, web search, maps navigation, and the
 * user's own voice shortcuts ("good night").
 *
 * Media volume ("volume up", "mute") belongs to the media feature.
 */
object PhoneControlFeature : Feature {
    override val name = "Phone controls & apps"
    override fun handlers(): List<CommandHandler> = listOf(
        ShortcutRunHandler,
        ShortcutCreateHandler,
        ShortcutDeleteHandler,
        ShortcutListHandler,
        CameraHandler,
        ScreenshotHandler,
        FlashlightHandler,
        StreamVolumeHandler,
        RingerModeHandler,
        BatteryHandler,
        BrightnessHandler,
        ConnectivityToggleHandler,
        SystemNavHandler,
        NavigateHandler,
        WebSearchHandler,
        OpenAppHandler,
    )
}
