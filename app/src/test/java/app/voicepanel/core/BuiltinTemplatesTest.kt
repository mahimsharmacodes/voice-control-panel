package app.voicepanel.core

import app.voicepanel.core.builtin.DateHandler
import app.voicepanel.core.builtin.HelpHandler
import app.voicepanel.core.builtin.TimeHandler
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BuiltinTemplatesTest {
    private fun cmd(s: String) = TextNormalizer.normalize(s).let { Command(s, it) }

    @Test fun time() {
        assertNotNull(TimeHandler.match(cmd("What's the time?")))
        assertNotNull(TimeHandler.match(cmd("what time is it")))
        assertNotNull(TimeHandler.match(cmd("kitne baje hain")))
        assertNull(TimeHandler.match(cmd("call mom")))
    }

    @Test fun date() = assertNotNull(DateHandler.match(cmd("what's the date today")))
    @Test fun help() = assertNotNull(HelpHandler.match(cmd("Hey, what can you do?")))
}
