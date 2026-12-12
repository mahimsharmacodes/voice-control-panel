package app.voicepanel.features.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {
    private fun note(app: String, title: String, text: String = "hi", time: Long = 0, reply: Boolean = true, pkg: String = "") =
        Note(key = "$app|$title|$time", app = app, title = title, text = text, postTime = time, canReply = reply, packageName = pkg)

    @Test fun cleanTitle() {
        assertEquals("Rahul", Notes.cleanTitle("Rahul (3 messages)"))
        assertEquals("Family: Rahul", Notes.cleanTitle("Family: Rahul"))
        assertEquals("Mom", Notes.cleanTitle("Mom"))
    }

    @Test fun summaryEmpty() {
        assertEquals("You have no notifications.", Notes.summary(emptyList()))
        assertEquals("You have no WhatsApp notifications.", Notes.summary(emptyList(), "WhatsApp notifications"))
    }

    @Test fun summaryDedupesAndLimits() {
        val notes = listOf(
            note("WhatsApp", "Rahul", "old", time = 1),
            note("WhatsApp", "Rahul (2 messages)", "new", time = 2),
        ) + (3..8).map { note("Gmail", "Mail $it", "subject $it", time = it.toLong()) }
        val s = Notes.summary(notes)
        assertTrue(s, s.startsWith("You have 7 notifications."))
        assertTrue(s, s.contains("Gmail, Mail 8: subject 8."))
        assertTrue(s, s.endsWith("And 2 more."))
        assertTrue(s, !s.contains("old"))
    }

    @Test fun lineSkipsTitleSameAsApp() {
        assertEquals("Clock: Alarm in 5 minutes.", Notes.line(note("Clock", "Clock", "Alarm in 5 minutes")))
        assertEquals("WhatsApp, Mom: are you coming?", Notes.line(note("WhatsApp", "Mom", "are you coming?")))
    }

    @Test fun shorten() {
        val long = "word ".repeat(60)
        val s = Notes.shorten(long)
        assertTrue(s.length <= 141)
        assertTrue(s.endsWith("…"))
    }

    @Test fun fromApp() {
        val notes = listOf(note("WhatsApp", "A"), note("Gmail", "B"), note("Messages", "C", pkg = "com.google.android.apps.messaging"))
        assertEquals(listOf("A"), Notes.fromApp(notes, "whatsapp").map { it.title })
        assertEquals(listOf("B"), Notes.fromApp(notes, "gmail").map { it.title })
        assertEquals(listOf("C"), Notes.fromApp(notes, "messages").map { it.title })
    }

    @Test fun splitReplySimple() {
        val notes = listOf(note("WhatsApp", "Rahul Sharma"), note("WhatsApp", "Mom"))
        val t = Notes.splitReply("rahul i am on my way", notes)!!
        assertEquals("Rahul Sharma", t.note.title)
        assertEquals("i am on my way", t.message)

        val t2 = Notes.splitReply("rahul sharma ok", notes)!!
        assertEquals("Rahul Sharma", t2.note.title)
        assertEquals("ok", t2.message)

        val t3 = Notes.splitReply("mom", notes)!!
        assertEquals("Mom", t3.note.title)
        assertEquals("", t3.message)
    }

    @Test fun splitReplyFuzzyAndGroups() {
        val notes = listOf(note("WhatsApp", "Priti (2 messages)"), note("WhatsApp", "Family: Rahul"))
        assertEquals("Priti (2 messages)", Notes.splitReply("preeti coming", notes)!!.note.title)
        val g = Notes.splitReply("family dinner at 8", notes)!!
        assertEquals("Family: Rahul", g.note.title)
        assertEquals("dinner at 8", g.message)
    }

    @Test fun splitReplyNoMatch() {
        assertNull(Notes.splitReply("vikram hello", listOf(note("WhatsApp", "Mom"))))
        assertNull(Notes.splitReply("", listOf(note("WhatsApp", "Mom"))))
    }

    @Test fun findByName() {
        val notes = listOf(note("WhatsApp", "Rahul Sharma"), note("Telegram", "Mom"))
        assertEquals("Rahul Sharma", Notes.findByName("rahul", notes)!!.title)
        assertNull(Notes.findByName("vikram", notes))
    }

    @Test fun stripWords() {
        assertEquals("rahul hi", Notes.stripReplyWords("yes reply to rahul hi"))
        assertEquals("mom ok", Notes.stripReplyWords("mom ok"))
        assertEquals("I'm late", Notes.stripConnector("saying I'm late"))
        assertEquals("ok", Notes.stripConnector("ok"))
    }
}
