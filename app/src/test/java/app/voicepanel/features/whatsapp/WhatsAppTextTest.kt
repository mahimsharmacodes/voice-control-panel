package app.voicepanel.features.whatsapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppTextTest {
    private val contacts = listOf("Rahul Sharma", "Rahul", "Mom", "Priya Singh", "Dr. Mehta")

    @Test fun splitsShortName() {
        val s = NameSplitter.split("mom i am late", contacts)!!
        assertEquals("mom", s.name)
        assertEquals("i am late", s.message)
    }

    @Test fun prefersLongerFullName() {
        val s = NameSplitter.split("rahul sharma see you soon", contacts)!!
        assertEquals("rahul sharma", s.name)
        assertEquals("see you soon", s.message)
    }

    @Test fun firstNameOnly() {
        val s = NameSplitter.split("priya call me back", contacts)!!
        assertEquals("priya", s.name)
        assertEquals("call me back", s.message)
    }

    @Test fun nameWithoutMessage() {
        val s = NameSplitter.split("mom", contacts)!!
        assertEquals("mom", s.name)
        assertEquals("", s.message)
    }

    @Test fun spokenNumber() {
        val s = NameSplitter.split("98765 43210 hello there", emptyList())!!
        assertEquals("98765 43210", s.name)
        assertEquals("hello there", s.message)
    }

    @Test fun unknownName() = assertNull(NameSplitter.split("zyxw hello", contacts))

    @Test fun internationalNumbers() {
        assertEquals("919876543210", WaNumbers.toInternational("+91 98765-43210", "1"))
        assertEquals("919876543210", WaNumbers.toInternational("98765 43210", "91"))
        assertEquals("919876543210", WaNumbers.toInternational("09876543210", "91"))
        assertEquals("919876543210", WaNumbers.toInternational("00919876543210", "1"))
        assertEquals("919876543210", WaNumbers.toInternational("919876543210", "91"))
        assertEquals("447700900123", WaNumbers.toInternational("07700 900123", "44"))
        assertEquals("15551234567", WaNumbers.toInternational("(555) 123-4567", "1"))
        assertEquals("9876543210", WaNumbers.toInternational("9876543210", ""))
        assertNull(WaNumbers.toInternational("123", "91"))
    }

    @Test fun numberDetection() {
        assertTrue(WaNumbers.looksLikeNumber("98765 43210"))
        assertFalse(WaNumbers.looksLikeNumber("rahul"))
        assertFalse(WaNumbers.looksLikeNumber("12"))
    }

    @Test fun callingCodes() {
        assertEquals("91", WaNumbers.callingCode("in"))
        assertEquals("1", WaNumbers.callingCode("US"))
        assertNull(WaNumbers.callingCode("xx"))
        assertNull(WaNumbers.callingCode(null))
    }

    @Test fun links() {
        assertEquals(
            "https://api.whatsapp.com/send?phone=919876543210&text=I%27m%20late%20%26%20sorry",
            WaNumbers.sendLink("919876543210", "I'm late & sorry"),
        )
        assertEquals("whatsapp://send?phone=91", WaNumbers.schemeLink("91", null))
        assertEquals("%E0%A4%A8%E0%A4%AE%E0%A4%B8%E0%A5%8D%E0%A4%A4%E0%A5%87", WaNumbers.encode("नमस्ते"))
    }

    @Test fun originalTextKeepsCasingAndTail() {
        // Normalizer drops trailing "thanks"; the message runs to the end of the raw text.
        assertEquals(
            "I'm running late, thanks!",
            MessageText.original("WhatsApp Rahul I'm running late, thanks!", "i'm running late", toEnd = true),
        )
        assertEquals(
            "Good Morning",
            MessageText.original("send Good Morning to mom on WhatsApp", "good morning", toEnd = false),
        )
        // Can't line up -> normalized text.
        assertEquals("what is up", MessageText.original("whatsapp rahul what's up", "what is up", toEnd = true))
    }

    @Test fun polish() {
        assertEquals("I am late", MessageText.polish("i am late"))
        assertEquals("Ok I'll come, I think", MessageText.polish("ok i'll come, i think"))
        assertEquals("Hi Rahul", MessageText.polish("Hi Rahul"))
        assertEquals("Main late hoon", MessageText.polish("main late hoon"))
    }
}
