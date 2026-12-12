package app.voicepanel.features.alarms

import app.voicepanel.core.TextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

class TimeParserTest {
    private fun n(s: String) = TextNormalizer.normalize(s)
    private fun time(s: String) = TimeParser.time(n(s))
    private fun dur(s: String) = TimeParser.duration(n(s))
    private fun whenOf(s: String) = TimeParser.parseWhen(n(s))

    // Saturday 12 Dec 2026, 3:30 PM
    private val now = LocalDateTime.of(2026, 12, 12, 15, 30)
    private fun at(s: String) = whenOf(s)!!.resolve(now)
    private fun dt(d: Int, h: Int, m: Int = 0, month: Int = 12, year: Int = 2026) =
        LocalDateTime.of(year, month, d, h, m)

    @Test fun clockTimes() {
        assertEquals(TimeOfDay(6, 0), time("6 am"))
        assertEquals(TimeOfDay(6, 0), time("6 a.m."))
        assertEquals(TimeOfDay(18, 30), time("6:30 pm"))
        assertEquals(TimeOfDay(18, 30), time("6:30 p.m."))
        assertEquals(TimeOfDay(6, 0, ambiguous = true), time("6"))
        assertEquals(TimeOfDay(6, 30, ambiguous = true), time("six thirty"))
        assertEquals(TimeOfDay(7, 45, ambiguous = true), time("quarter to 8"))
        assertEquals(TimeOfDay(6, 30, ambiguous = true), time("half past six"))
        assertEquals(TimeOfDay(6, 10, ambiguous = true), time("10 past 6"))
        assertEquals(TimeOfDay(18, 0), time("6 in the evening"))
        assertEquals(TimeOfDay(7, 0), time("7 o'clock in the morning"))
        assertEquals(TimeOfDay(12, 0), time("noon"))
        assertEquals(TimeOfDay(0, 0), time("midnight"))
        assertEquals(TimeOfDay(18, 45), time("18:45"))
        assertEquals(TimeOfDay(22, 0), time("10 at night"))
        assertEquals(TimeOfDay(6, 0), time("subah 6 baje"))
        assertEquals(TimeOfDay(22, 0), time("raat 10 baje"))
        assertEquals(TimeOfDay(17, 30), time("shaam saade 5 baje"))
        assertEquals(TimeOfDay(6, 0, ambiguous = true), time("6 baje"))
        assertEquals(TimeOfDay(7, 5, ambiguous = true), time("7 oh 5"))
        assertNull(time("drink water"))
        assertNull(time("6 5"))
        assertNull(time("13 am"))
    }

    @Test fun durations() {
        assertEquals(600L, dur("10 minutes"))
        assertEquals(600L, dur("ten mins"))
        assertEquals(5400L, dur("1 hour 30 minutes"))
        assertEquals(5400L, dur("an hour and a half"))
        assertEquals(5400L, dur("one and a half hours"))
        assertEquals(1800L, dur("half an hour"))
        assertEquals(90L, dur("90 seconds"))
        assertEquals(3660L, dur("1 hour and 1 minute"))
        assertEquals(5400L, dur("dedh ghanta"))
        assertEquals(1800L, dur("aadha ghanta"))
        assertEquals(1500L, dur("twenty five minutes"))
        assertEquals(900L, dur("a quarter of an hour"))
        assertNull(dur("10"))
        assertNull(dur("minutes"))
        assertNull(dur("10 apples"))
    }

    @Test fun nextOccurrence() {
        assertEquals(dt(13, 6), at("6 am"))          // 6 am already passed today
        assertEquals(dt(12, 18), at("6"))            // ambiguous: 6 pm comes first
        assertEquals(dt(13, 3), at("3"))             // 3 pm passed, 3 am tomorrow next
        assertEquals(dt(12, 15, 40), at("in 10 minutes"))
        assertEquals(dt(12, 17, 30), at("2 hours from now"))
        assertEquals(dt(12, 16, 0), at("30 minute baad"))
    }

    @Test fun days() {
        assertEquals(dt(13, 9), at("tomorrow"))
        assertEquals(dt(13, 8), at("tomorrow at 8"))
        assertEquals(dt(13, 15), at("tomorrow at 3"))          // 1..6 guessed as PM
        assertEquals(dt(13, 18), at("at 6 pm tomorrow"))
        assertEquals(dt(13, 6), at("kal subah 6 baje"))
        assertEquals(dt(12, 21), at("tonight at 9"))
        assertEquals(dt(12, 21), at("tonight"))
        assertEquals(dt(12, 18), at("today at 6"))
        assertEquals(dt(14, 10), at("on monday at 10 am"))
        assertEquals(dt(19, 9), at("on saturday"))              // today is Saturday: next week
        assertEquals(dt(18, 17), at("next friday at 5 pm"))
        assertEquals(dt(25, 10), at("on 25th december at 10 am"))
        assertEquals(dt(5, 9, month = 1, year = 2027), at("january 5"))
        assertEquals(dt(14, 9), at("day after tomorrow"))
        assertEquals(dt(13, 19), at("tomorrow evening at 7"))
        assertNotNull(whenOf("tomorrow morning"))
        assertEquals(dt(13, 7), at("7 tomorrow morning"))
        assertEquals(dt(13, 6), whenOf("6 tomorrow")!!.resolve(now, morningFrom = 4)) // alarms
        assertEquals(dt(13, 18), at("6 tomorrow"))                                      // meetings
        assertEquals(DayRef.Weekday(DayOfWeek.MONDAY), whenOf("monday ko")!!.day)
        assertNull(whenOf("drink water"))
        assertNull(whenOf("tomorrow drink water"))
    }

    @Test fun calendarDays() {
        assertEquals(java.util.Calendar.SUNDAY, AlarmIntents.calendarDay(DayOfWeek.SUNDAY))
        assertEquals(java.util.Calendar.MONDAY, AlarmIntents.calendarDay(DayOfWeek.MONDAY))
        assertEquals(java.util.Calendar.SATURDAY, AlarmIntents.calendarDay(DayOfWeek.SATURDAY))
    }

    @Test fun speaking() {
        assertEquals("6 AM", TimeParser.speakTime(java.time.LocalTime.of(6, 0)))
        assertEquals("12:05 PM", TimeParser.speakTime(java.time.LocalTime.of(12, 5)))
        assertEquals("tomorrow at 6 AM", TimeParser.speakDateTime(dt(13, 6), now))
        assertEquals("on Monday at 10 AM", TimeParser.speakDateTime(dt(14, 10), now))
        assertEquals("1 hour 30 minutes", TimeParser.speakDuration(5400))
    }
}
