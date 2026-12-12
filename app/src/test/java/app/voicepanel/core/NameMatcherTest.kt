package app.voicepanel.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NameMatcherTest {
    private fun s(q: String, name: String) = NameMatcher.score(NameMatcher.norm(q), NameMatcher.norm(name))

    @Test fun exact() = assertEquals(1.0, s("Mom", "mom"), 0.0)
    @Test fun firstName() = assertTrue(s("rahul", "Rahul Sharma") >= 0.9)
    @Test fun allWords() = assertTrue(s("sharma rahul", "Rahul Sharma") >= 0.85)
    @Test fun misheard() = assertTrue(s("rahool", "Rahul") >= 0.6)
    @Test fun unrelated() = assertTrue(s("mom", "Rahul Sharma") < 0.6)
}
