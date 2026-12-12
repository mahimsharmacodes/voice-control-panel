package app.voicepanel.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TemplatesTest {
    private fun m(p: String, t: String) = Template(p).match(t)

    @Test fun literal() {
        assertEquals(emptyMap<String, String>(), m("help", "help"))
        assertNull(m("help", "help me"))
    }

    @Test fun slot() {
        assertEquals(mapOf("name" to "mom"), m("call {name}", "call mom"))
        assertEquals(mapOf("name" to "john smith"), m("call {name}", "call john smith"))
        assertNull(m("call {name}", "call"))
    }

    @Test fun optionalAndAlternatives() {
        val t = Templates("[please] (call|dial|phone) {name} [on speaker]")
        assertEquals(mapOf("name" to "mom"), t.match("dial mom"))
        assertEquals(mapOf("name" to "mom"), t.match("please phone mom on speaker"))
        assertNull(t.match("text mom"))
    }

    @Test fun multiWordAlternatives() {
        val t = Template("(turn on|switch on|enable) [the] {thing}")
        assertEquals(mapOf("thing" to "flashlight"), t.match("switch on the flashlight"))
        assertEquals(mapOf("thing" to "wifi"), t.match("enable wifi"))
    }

    @Test fun twoSlots() {
        val t = Template("(send|text) {message} to {name} [on whatsapp]")
        assertEquals(mapOf("message" to "i am late", "name" to "rahul"), t.match("send i am late to rahul"))
        assertEquals(mapOf("message" to "hi", "name" to "rahul"), t.match("text hi to rahul on whatsapp"))
    }

    @Test fun hinglishOrder() {
        val t = Template("{name} ko (call|phone) karo")
        assertEquals(mapOf("name" to "mummy"), t.match("mummy ko call karo"))
    }

    @Test fun whitespaceTolerant() {
        assertEquals(mapOf("name" to "mom"), m("call {name}", "  call   mom "))
    }
}
