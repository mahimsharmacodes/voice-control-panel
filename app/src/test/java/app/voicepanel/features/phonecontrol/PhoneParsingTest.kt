package app.voicepanel.features.phonecontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneParsingTest {
    @Test fun levels() {
        assertEquals(50, PhoneParsing.parseLevel("50 percent"))
        assertEquals(50, PhoneParsing.parseLevel("50"))
        assertEquals(50, PhoneParsing.parseLevel("fifty"))
        assertEquals(50, PhoneParsing.parseLevel("half"))
        assertEquals(100, PhoneParsing.parseLevel("max"))
        assertEquals(100, PhoneParsing.parseLevel("250"))
        assertNull(PhoneParsing.parseLevel("loud"))
        // "volume 7" on a 15-step stream = 47%; "7 percent" stays 7.
        assertEquals(47, PhoneParsing.parseLevel("7", stepMax = 15))
        assertEquals(7, PhoneParsing.parseLevel("7 percent", stepMax = 15))
        assertEquals(80, PhoneParsing.parseLevel("80", stepMax = 15))
    }

    @Test fun scale() {
        assertEquals(0, PhoneParsing.scale(0, 0, 15))
        assertEquals(15, PhoneParsing.scale(100, 0, 15))
        assertEquals(8, PhoneParsing.scale(50, 0, 15))
        assertEquals(128, PhoneParsing.scale(50, 1, 255))
    }

    @Test fun splitActions() {
        assertEquals(
            listOf("turn on do not disturb", "turn off wifi", "set brightness to 10"),
            PhoneParsing.splitActions("turn on do not disturb and then turn off wifi, set brightness to 10"),
        )
        assertEquals(listOf("silent mode", "torch off"), PhoneParsing.splitActions("silent mode aur torch off"))
    }

    @Test fun shortcutsRoundTrip() {
        val m = linkedMapOf("good night" to listOf("silent mode", "torch off"), "morning" to listOf("battery level"))
        assertEquals(m, PhoneParsing.decodeShortcuts(PhoneParsing.encodeShortcuts(m)))
        assertTrue(PhoneParsing.decodeShortcuts(null).isEmpty())
        assertTrue(PhoneParsing.decodeShortcuts("garbage").isEmpty())
    }

    @Test fun onOff() {
        assertEquals(true, PhoneParsing.onOff("on"))
        assertEquals(false, PhoneParsing.onOff("band karo"))
        assertNull(PhoneParsing.onOff("purple"))
    }

    private val apps = listOf(
        AppEntry("Instagram", "com.instagram.android", "a"),
        AppEntry("Google", "com.google.android.googlequicksearchbox", "a"),
        AppEntry("Google Play Store", "com.android.vending", "a"),
        AppEntry("Maps", "com.google.android.apps.maps", "a"),
        AppEntry("Calculator", "com.miui.calculator", "a"),
        AppEntry("Gallery", "com.miui.gallery", "a"),
        AppEntry("GPay", "com.google.android.apps.nbu.paisa.user", "a"),
        AppEntry("WhatsApp", "com.whatsapp", "a"),
        AppEntry("YouTube", "com.google.android.youtube", "a"),
        AppEntry("Settings", "com.android.settings", "a"),
    )

    private fun top(q: String) = AppMatcher.rank(q, apps).firstOrNull()?.app?.packageName

    @Test fun appMatching() {
        assertEquals("com.instagram.android", top("instagram"))
        assertEquals("com.instagram.android", top("insta"))
        assertEquals("com.instagram.android", top("the instagram app"))
        assertEquals("com.google.android.googlequicksearchbox", top("google"))
        assertEquals("com.android.vending", top("play store"))
        assertEquals("com.google.android.apps.maps", top("google maps"))
        assertEquals("com.miui.calculator", top("calculator"))
        assertEquals("com.miui.calculator", top("calc"))
        assertEquals("com.miui.gallery", top("photos"))
        assertEquals("com.google.android.apps.nbu.paisa.user", top("google pay"))
        assertEquals("com.whatsapp", top("whats app"))
        assertEquals("com.google.android.youtube", top("you tube"))
        assertNull(top("zomato"))
        assertFalse(AppMatcher.isAmbiguous(AppMatcher.rank("google", apps)))
    }
}
