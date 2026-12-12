package app.voicepanel.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TextNormalizerTest {
    private fun n(s: String) = TextNormalizer.normalize(s)

    @Test fun lowercasesAndStripsPunctuation() = assertEquals("call mom", n("Call Mom!"))
    @Test fun stripsLeadingFillers() = assertEquals("call mom", n("Hey, can you please call mom"))
    @Test fun stripsTrailingFillers() = assertEquals("open youtube", n("open YouTube for me please"))
    @Test fun fixesSplitWords() = assertEquals("open whatsapp", n("open whats app"))
    @Test fun keepsDigitsAndPlus() = assertEquals("call +91 98765 43210", n("Call +91 98765-43210."))
    @Test fun contraction() = assertEquals("what is the time", n("What's the time?"))
    @Test fun onlyFiller() = assertEquals("", n("okay"))
}
