package app.voicepanel.features.whatsapp

import app.voicepanel.core.TextNormalizer
import app.voicepanel.features.whatsapp.WhatsAppCommand.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppCommandTest {
    private fun p(s: String) = WhatsAppCommand.parse(TextNormalizer.normalize(s))

    private fun assertSend(s: String, name: String, message: String) {
        val c = p(s) ?: throw AssertionError("no match: $s")
        assertEquals(s, Kind.SEND, c.kind)
        assertEquals(s, name, c.target)
        assertEquals(s, message, c.message)
    }

    private fun assertSplit(s: String, rest: String) {
        val c = p(s) ?: throw AssertionError("no match: $s")
        assertEquals(s, Kind.SEND_SPLIT, c.kind)
        assertEquals(s, rest, c.target)
    }

    @Test fun messageThenName() {
        assertSend("Send I'm running late to Rahul on WhatsApp", "rahul", "i'm running late")
        assertSend("text good morning to mom via whatsapp", "mom", "good morning")
        assertSend("on WhatsApp send hello to Priya", "priya", "hello")
        assertTrue(p("send hi to rahul on whatsapp")!!.messageIsLast.not())
    }

    @Test fun nameThenMessage() {
        assertSend("WhatsApp Rahul saying I'm late", "rahul", "i'm late")
        assertSend("send a WhatsApp to mom saying call me", "mom", "call me")
        assertSend("tell Priya on WhatsApp that dinner is ready", "priya", "dinner is ready")
        assertSend("on whatsapp tell papa I reached", "papa", "i reached")
    }

    @Test fun nameAndMessageRunTogether() {
        assertSplit("WhatsApp Rahul I'm running late", "rahul i'm running late")
        assertSplit("whats app mom good night", "mom good night")
        assertSplit("send a whatsapp message to Rahul Sharma see you soon", "rahul sharma see you soon")
        assertSplit("message mom on whatsapp", "mom")
        assertSplit("send whatsapp to Rahul", "rahul")
    }

    @Test fun messageWordsAreNotSeparators() {
        // "that" inside the message must not end the name.
        assertSplit("whatsapp mom I think that we should go", "mom i think that we should go")
    }

    @Test fun hinglish() {
        assertSend("Rahul ko WhatsApp karo ki main late hoon", "rahul", "main late hoon")
        assertSend("mummy ko whatsapp pe bolo khana ready hai", "mummy", "khana ready hai")
        assertSend("rahul ko whatsapp pe hello bhejo", "rahul", "hello")
        assertSend("whatsapp par papa ko bolo ki main aa raha hoon", "papa", "main aa raha hoon")
    }

    @Test fun openChat() {
        val c = p("open WhatsApp chat with Priya")!!
        assertEquals(Kind.OPEN_CHAT, c.kind)
        assertEquals("priya", c.target)
        assertEquals(Kind.OPEN_CHAT, p("open rahul on whatsapp")!!.kind)
        assertEquals(Kind.OPEN_CHAT, p("rahul ka whatsapp chat kholo")!!.kind)
    }

    @Test fun business() {
        val c = p("WhatsApp Business Rahul invoice sent")!!
        assertTrue(c.business)
        assertEquals("rahul invoice sent", c.target)
        assertTrue(p("send hi to rahul on whatsapp business")!!.business)
        assertTrue(p("send hi to rahul on whatsapp")!!.business.not())
    }

    @Test fun notOurs() {
        assertNull(p("open whatsapp"))
        assertNull(p("whatsapp"))
        assertNull(p("whatsapp call rahul"))
        assertNull(p("whatsapp video call mom"))
        assertNull(p("call rahul"))
        assertNull(p("send hi to rahul"))
    }
}
