package app.voicepanel.features.notifications

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.TextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationTemplatesTest {
    private fun slots(h: CommandHandler, said: String): Map<String, String>? {
        val t = TextNormalizer.normalize(said)
        return h.match(Command(said, t))?.slots
    }

    @Test fun read() {
        val h = ReadNotificationsHandler
        assertEquals(emptyMap<String, String>(), slots(h, "Read my notifications"))
        assertEquals(emptyMap<String, String>(), slots(h, "read my new notifications"))
        assertEquals(emptyMap<String, String>(), slots(h, "do I have any notifications?"))
        assertEquals(emptyMap<String, String>(), slots(h, "any new notifications"))
        assertEquals(emptyMap<String, String>(), slots(h, "notifications sunao"))
        assertEquals(mapOf("app" to "whatsapp"), slots(h, "read my WhatsApp notifications"))
        assertEquals(mapOf("app" to "gmail"), slots(h, "check notifications from Gmail"))
        assertNull(slots(h, "read my messages"))
    }

    @Test fun reply() {
        val h = ReplyHandler
        assertEquals(mapOf("rest" to "rahul i am on my way"), slots(h, "Reply to Rahul I am on my way"))
        assertEquals(mapOf("rest" to "mom saying ok"), slots(h, "respond to mom saying ok"))
        assertEquals(emptyMap<String, String>(), slots(h, "reply"))
        assertEquals(mapOf("name" to "rahul", "message" to "main aa raha hoon"),
            slots(h, "rahul ko reply karo main aa raha hoon"))
        assertEquals(mapOf("name" to "rahul"), slots(h, "rahul ko reply karo"))
        assertNull(slots(h, "call rahul"))
    }

    @Test fun clear() {
        val h = ClearNotificationsHandler
        assertEquals(emptyMap<String, String>(), slots(h, "clear all notifications"))
        assertEquals(mapOf("app" to "whatsapp"), slots(h, "dismiss WhatsApp notifications"))
        assertNotNull(slots(h, "notifications clear karo"))
    }
}
