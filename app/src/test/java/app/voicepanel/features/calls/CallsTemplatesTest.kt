package app.voicepanel.features.calls

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.TextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CallsTemplatesTest {
    private fun cmd(s: String) = TextNormalizer.normalize(s).let { Command(s, it) }

    /** Which handler wins among this feature's handlers, the way CommandRouter picks. */
    private fun winner(s: String): String? {
        val c = cmd(s)
        return CallsFeature.handlers()
            .mapNotNull { h -> h.match(c)?.let { h to it.confidence } }
            .maxWithOrNull(compareBy<Pair<CommandHandler, Double>> { it.second }.thenBy { it.first.priority })
            ?.first?.id
    }

    @Test fun dial() {
        val m = DialHandler.match(cmd("Call Mom"))!!
        assertEquals("mom", m["name"]); assertEquals("false", m["speaker"])
        val s = DialHandler.match(cmd("please call Rahul Sharma on speaker"))!!
        assertEquals("rahul sharma", s["name"]); assertEquals("true", s["speaker"])
        assertEquals("mummy", DialHandler.match(cmd("mummy ko call karo"))!!["name"])
        assertEquals("papa", DialHandler.match(cmd("papa ko speaker pe call karo"))!!["name"])
        assertEquals("98765 43210", DialHandler.match(cmd("dial 98765 43210"))!!["name"])
        assertEquals("dad", DialHandler.match(cmd("give dad a call"))!!["name"])
        assertNull(DialHandler.match(cmd("call rahul on whatsapp")))
        assertNull(DialHandler.match(cmd("call back")))
        assertNull(DialHandler.match(cmd("call kaat do")))
    }

    @Test fun routing() {
        assertEquals("calls.dial", winner("call mom"))
        assertEquals("calls.redial", winner("call back"))
        assertEquals("calls.redial", winner("call him back"))
        assertEquals("calls.redial", winner("redial"))
        assertEquals("calls.end", winner("hang up"))
        assertEquals("calls.end", winner("cut the call"))
        assertEquals("calls.end", winner("call kaat do"))
        assertEquals("calls.answer", winner("answer the call"))
        assertEquals("calls.answer", winner("call uthao"))
        assertEquals("calls.speaker", winner("turn on speaker"))
        assertEquals("calls.speaker", winner("put the call on speaker"))
        assertEquals("calls.lastcaller", winner("who called me"))
        assertEquals("calls.lastcaller", winner("any missed calls"))
        assertEquals("calls.sms.send", winner("text mom I'm late"))
        assertEquals("calls.sms.send", winner("send a message to Rahul saying hi"))
        assertEquals("calls.sms.read", winner("read my last message"))
        assertEquals("calls.sms.read", winner("what did Rahul text me"))
        assertNull(winner("stop"))
        assertNull(winner("send hi to rahul on whatsapp"))
        assertNull(winner("read my whatsapp messages"))
    }

    @Test fun answerAndEnd() {
        assertNotNull(AnswerCallHandler.match(cmd("pick up")))
        assertNotNull(AnswerCallHandler.match(cmd("answer on speaker")))
        assertNotNull(EndCallHandler.match(cmd("reject the call")))
        assertNotNull(EndCallHandler.match(cmd("decline")))
        assertNull(EndCallHandler.match(cmd("end")))
    }

    @Test fun sendSms() {
        val e = SendSmsHandler.match(cmd("Send a message to Rahul saying see you at 5"))!!
        assertEquals("rahul", e["name"]); assertEquals("see you at 5", e["message"])
        assertEquals("mom i'm running late", SendSmsHandler.match(cmd("text mom I'm running late"))!!["rest"])
        assertEquals("rahul sharma hello", SendSmsHandler.match(cmd("send a message to Rahul Sharma hello"))!!["rest"])
        val h = SendSmsHandler.match(cmd("papa ko message bhejo ki ghar aa raha hoon"))!!
        assertEquals("papa", h["name"]); assertEquals("ghar aa raha hoon", h["message"])
        val f = SendSmsHandler.match(cmd("send happy birthday to Priya"))!!
        assertEquals("priya", f["name"]); assertEquals("happy birthday", f["message"])
        assertNotNull(SendSmsHandler.match(cmd("send a message")))
        assertEquals("mom", SendSmsHandler.match(cmd("text mom"))!!["rest"])
        assertNull(SendSmsHandler.match(cmd("message rahul on whatsapp hi")))
    }

    @Test fun readSms() {
        assertEquals("last", ReadSmsHandler.match(cmd("read my last message"))!!["mode"])
        assertEquals("last", ReadSmsHandler.match(cmd("what's my latest text"))!!["mode"])
        assertEquals("unread", ReadSmsHandler.match(cmd("any new messages"))!!["mode"])
        assertEquals("unread", ReadSmsHandler.match(cmd("read my messages"))!!["mode"])
        val f = ReadSmsHandler.match(cmd("read messages from mom"))!!
        assertEquals("from", f["mode"]); assertEquals("mom", f["name"])
        assertEquals("rahul", ReadSmsHandler.match(cmd("what did Rahul text me"))!!["name"])
        assertEquals("didi", ReadSmsHandler.match(cmd("didi ka message padho"))!!["name"])
        assertNull(ReadSmsHandler.match(cmd("read my notifications")))
    }
}
