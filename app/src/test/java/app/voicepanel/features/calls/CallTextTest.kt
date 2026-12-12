package app.voicepanel.features.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class CallTextTest {
    @Test fun numbers() {
        assertEquals("9876543210", CallText.parseNumber("98765 43210"))
        assertEquals("+919876543210", CallText.parseNumber("+91 98765 43210"))
        assertEquals("+919876543210", CallText.parseNumber("plus 91 9876543210"))
        assertEquals("9886", CallText.parseNumber("nine double eight six"))
        assertEquals("100", CallText.parseNumber("number 100"))
        assertEquals("112", CallText.parseNumber("one one two"))
        assertNull(CallText.parseNumber("mom"))
        assertNull(CallText.parseNumber("rahul 2"))
        assertNull(CallText.parseNumber("12"))
        assertNull(CallText.parseNumber("to for"))
    }

    @Test fun numberHelpers() {
        assertEquals("9876543210", CallText.numberKey("+91 98765-43210"))
        assertEquals(true, CallText.isDialable("+919876543210"))
        assertEquals(false, CallText.isDialable("VM-HDFCBK"))
        assertEquals("1 0 0", CallText.spokenNumber("100"))
    }

    @Test fun pickOption() {
        val opts = listOf("Rahul Sharma", "Rahul Verma", "Rahul Gupta")
        assertEquals(0, CallText.pickOption("the first one", opts))
        assertEquals(1, CallText.pickOption("second", opts))
        assertEquals(1, CallText.pickOption("number two", opts))
        assertEquals(2, CallText.pickOption("last", opts))
        assertEquals(1, CallText.pickOption("dusra wala", opts))
        assertEquals(1, CallText.pickOption("verma", opts))
        assertEquals(2, CallText.pickOption("Rahul Gupta", opts))
        assertNull(CallText.pickOption("rahul", opts))
        assertNull(CallText.pickOption("pizza", opts))
    }

    @Test fun decisive() {
        assertEquals(0, CallText.decisive(listOf(1.0)))
        assertEquals(0, CallText.decisive(listOf(1.0, 0.9)))
        assertNull(CallText.decisive(listOf(0.9, 0.9)))
        assertEquals(0, CallText.decisive(listOf(0.9, 0.7)))
        assertNull(CallText.decisive(emptyList()))
    }

    @Test fun splits() {
        val s = CallText.nameMessageSplits("rahul sharma i am late")
        assertEquals("rahul" to "sharma i am late", s[0])
        assertEquals("rahul sharma" to "i am late", s[1])
        val n = CallText.nameMessageSplits("98765 43210 i am late")
        assertEquals("98765 43210" to "i am late", n[0])
        assertEquals(emptyList<Pair<String, String>>(), CallText.nameMessageSplits("mom"))
        // "rahul" 0.9, "rahul sharma" 1.0 -> second
        assertEquals(1, CallText.bestSplit(listOf(0.9, 1.0, 0.3), listOf(1, 2, 3)))
        // equal scores -> longer name
        assertEquals(1, CallText.bestSplit(listOf(1.0, 1.0), listOf(1, 2)))
        assertNull(CallText.bestSplit(listOf(0.2, 0.5), listOf(1, 2)))
    }

    @Test fun labels() {
        assertEquals("rahul" to CallText.Label.MOBILE, CallText.splitLabel("rahul on his mobile"))
        assertEquals("dad" to CallText.Label.WORK, CallText.splitLabel("dad office"))
        assertEquals("mom" to null, CallText.splitLabel("mom"))
        assertEquals("home" to null, CallText.splitLabel("home"))
        assertEquals(true, CallText.labelFits("Mobile", CallText.Label.MOBILE))
        assertEquals(true, CallText.labelFits("Work", CallText.Label.WORK))
        assertEquals(false, CallText.labelFits("Home", CallText.Label.MOBILE))
    }

    @Test fun original() {
        assertEquals("I'm running late, sorry!", CallText.original("Text mom I'm running late, sorry!", "i'm running late sorry", true))
        assertEquals("come home now", CallText.original("text mom come home now", "come home", true))
        assertEquals("see you at 5:30", CallText.original("text Priya saying see you at 5:30", "see you at 5:30", true))
        assertEquals("ghar aa raha hoon", CallText.original("papa ko message bhejo ki ghar aa raha hoon", "ghar aa raha hoon", true))
        assertEquals("hi", CallText.original("something else", "hi", true))
    }

    @Test fun spokenWhen() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.MARCH, 12, 15, 40, 0) }.timeInMillis
        assertEquals("just now", CallText.spokenWhen(now - 20_000, now))
        assertEquals("5 minutes ago", CallText.spokenWhen(now - 5 * 60_000, now))
        assertEquals("at 1:05 PM", CallText.spokenWhen(now - (2 * 60 + 35) * 60_000L, now, Locale.US))
        val yesterday = Calendar.getInstance().apply { set(2026, Calendar.MARCH, 11, 9, 5, 0) }.timeInMillis
        assertEquals("yesterday at 9:05 AM", CallText.spokenWhen(yesterday, now, Locale.US))
    }

    @Test fun forSpeech() {
        assertEquals("short", CallText.forSpeech("  short "))
        assert(CallText.forSpeech("word ".repeat(200), 50).endsWith("… and more"))
    }
}
