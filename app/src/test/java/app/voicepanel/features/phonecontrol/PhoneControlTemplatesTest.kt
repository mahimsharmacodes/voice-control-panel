package app.voicepanel.features.phonecontrol

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.TextNormalizer
import app.voicepanel.core.builtin.TimeHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneControlTemplatesTest {
    private fun cmd(s: String) = TextNormalizer.normalize(s).let { Command(s, it) }

    /** Which of this feature's handlers wins, the way the router picks (confidence, then priority). */
    private fun winner(s: String): CommandHandler? {
        val c = cmd(s)
        return PhoneControlFeature.handlers()
            .mapNotNull { h -> h.match(c)?.let { h to it.confidence } }
            .maxWithOrNull(compareBy<Pair<CommandHandler, Double>> { it.second }.thenBy { it.first.priority })
            ?.first
    }

    private fun assertWinner(expected: CommandHandler, vararg phrases: String) {
        for (p in phrases) assertEquals("for \"$p\"", expected.id, winner(p)?.id)
    }

    @Test fun openApp() {
        assertWinner(OpenAppHandler, "open Instagram", "launch the calculator app", "spotify kholo", "Open Google Pay")
        assertEquals("instagram", OpenAppHandler.match(cmd("open instagram"))!!["app"])
        assertTrue(OpenAppHandler.match(cmd("open instagram"))!!.confidence < 1.0)
    }

    @Test fun camera() {
        assertWinner(CameraHandler, "open camera", "take a photo", "take a selfie", "click a picture", "record a video", "selfie lo")
    }

    @Test fun screenshot() = assertWinner(ScreenshotHandler, "take a screenshot", "screenshot", "screenshot lo")

    @Test fun flashlight() {
        assertWinner(FlashlightHandler, "turn on the flashlight", "torch off", "switch off the torch", "flashlight", "toggle torch", "flash light on", "torch jalao")
        assertEquals("on", FlashlightHandler.match(cmd("turn on the flashlight"))!!["state"])
        assertNull(FlashlightHandler.match(cmd("turn purple the torch")))
    }

    @Test fun streamVolume() {
        assertWinner(StreamVolumeHandler, "ringer volume up", "increase the alarm volume", "set alarm volume to 80 percent", "mute notification sound")
        // Media volume belongs to the media feature.
        assertNull(StreamVolumeHandler.match(cmd("volume up")))
        assertNull(StreamVolumeHandler.match(cmd("increase the volume")))
        assertNull(StreamVolumeHandler.match(cmd("set volume to 50")))
    }

    @Test fun ringerMode() {
        assertWinner(RingerModeHandler,
            "put the phone on silent", "silent mode", "turn on silent mode", "vibrate mode",
            "phone silent karo", "turn off silent", "normal mode", "turn on do not disturb", "DND off",
        )
    }

    @Test fun battery() = assertWinner(BatteryHandler,
        "battery level", "what's my battery percentage", "how much battery is left", "battery kitni hai", "is the phone charging")

    @Test fun brightness() = assertWinner(BrightnessHandler,
        "brightness 50 percent", "brightness up", "dim the screen", "set brightness to 30", "increase brightness", "max brightness", "turn off auto brightness")

    @Test fun toggles() {
        assertWinner(ConnectivityToggleHandler,
            "turn on wifi", "Wi-Fi off", "turn off bluetooth", "switch on mobile data",
            "turn on airplane mode", "flight mode on", "turn on location", "wifi on karo", "open bluetooth settings",
        )
        val m = ConnectivityToggleHandler.match(cmd("turn off the wifi"))!!
        assertEquals("off", m["state"]); assertEquals("wifi", m["setting"])
        assertNull(ConnectivityToggleHandler.match(cmd("turn on the oven")))
    }

    @Test fun systemNav() = assertWinner(SystemNavHandler,
        "go home", "go to home screen", "show recent apps", "open quick settings", "lock the phone", "open the notification panel")

    @Test fun webSearch() {
        assertWinner(WebSearchHandler, "search for weather tomorrow", "google best biryani near me", "look up kotlin coroutines")
        assertEquals(1.0, WebSearchHandler.match(cmd("google cricket score"))!!.confidence, 0.0)
        assertTrue(WebSearchHandler.match(cmd("search lofi"))!!.confidence < 1.0)
        assertNull(WebSearchHandler.match(cmd("search lofi on youtube")))
        // Questions stay below specific handlers.
        assertTrue(WebSearchHandler.match(cmd("who is the prime minister"))!!.confidence < 0.7)
        assertNotNull(TimeHandler.match(cmd("what is the time")))
    }

    @Test fun navigate() {
        assertWinner(NavigateHandler, "navigate to India Gate", "directions to the airport", "take me home",
            "show Connaught Place on the map", "how do I get to the railway station", "airport ka rasta dikhao")
        assertEquals("india gate", NavigateHandler.match(cmd("navigate to India Gate"))!!["place"])
    }

    @Test fun shortcutCommands() {
        assertWinner(ShortcutCreateHandler, "create a shortcut good night to turn on silent mode and turn off wifi",
            "add a shortcut", "when I say good morning then turn off do not disturb")
        val m = ShortcutCreateHandler.match(cmd("create a shortcut called good night to turn on silent mode and turn off wifi"))!!
        assertEquals("good night", m["name"])
        assertEquals(listOf("turn on silent mode", "turn off wifi"), PhoneParsing.splitActions(m["actions"]!!))
        assertWinner(ShortcutDeleteHandler, "delete shortcut good night", "remove the good night shortcut")
        assertWinner(ShortcutListHandler, "list my shortcuts", "what shortcuts do i have")
    }
}
