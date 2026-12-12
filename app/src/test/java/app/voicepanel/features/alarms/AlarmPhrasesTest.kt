package app.voicepanel.features.alarms

import app.voicepanel.core.TextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

class AlarmPhrasesTest {
    private fun n(s: String) = TextNormalizer.normalize(s)
    private val now = LocalDateTime.of(2026, 12, 12, 15, 30) // Saturday

    @Test fun alarms() {
        val a = AlarmPhrases.alarm(n("alarm 6 am"))!!
        assertEquals(TimeOfDay(6, 0), a.whenSpec.time)
        assertEquals(TimeOfDay(6, 0), AlarmPhrases.alarm(n("Set an alarm for 6 a.m."))!!.whenSpec.time)
        assertEquals(TimeOfDay(7, 30), AlarmPhrases.alarm(n("wake me up at 7:30 am"))!!.whenSpec.time)
        assertEquals(TimeOfDay(5, 0), AlarmPhrases.alarm(n("subah 5 baje ka alarm laga do"))!!.whenSpec.time)
        assertEquals(TimeOfDay(6, 0), AlarmPhrases.alarm(n("set a 6 am alarm"))!!.whenSpec.time)
        assertEquals(480L * 60, AlarmPhrases.alarm(n("wake me up in 8 hours"))!!.whenSpec.relativeSeconds)
        assertEquals("gym", AlarmPhrases.alarm(n("alarm at 6 am for gym"))!!.label)
        assertEquals("gym", AlarmPhrases.alarm(n("set alarm for 6 am called gym"))!!.label)
        assertNotNull(AlarmPhrases.alarm(n("alarm for 6 am tomorrow")))
        assertNull(AlarmPhrases.alarm(n("alarm")))
        assertNull(AlarmPhrases.alarm(n("call mom")))
        assertNull(AlarmPhrases.alarm(n("set timer for 10 minutes")))
        assertNotNull(AlarmPhrases.bareAlarm.match(n("set an alarm")))
    }

    @Test fun repeatingAlarms() {
        val a = AlarmPhrases.alarm(n("set an alarm for 6 am every day"))!!
        assertEquals(7, a.repeat.size)
        assertEquals(TimeOfDay(6, 0), a.whenSpec.time)
        assertEquals(5, AlarmPhrases.alarm(n("alarm at 7 am on weekdays"))!!.repeat.size)
        assertEquals(listOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
            AlarmPhrases.alarm(n("alarm 6 am every monday and friday"))!!.repeat)
        assertEquals(listOf(DayOfWeek.SUNDAY), AlarmPhrases.alarm(n("set alarm on sundays at 9 am"))!!.repeat)
        assertEquals(7, AlarmPhrases.alarm(n("roz subah 6 baje ka alarm laga do"))!!.repeat.size)
    }

    @Test fun timers() {
        assertEquals(600L, AlarmPhrases.timer(n("timer 10 minutes"))!!.seconds)
        assertEquals(600L, AlarmPhrases.timer(n("Set a timer for 10 minutes"))!!.seconds)
        assertEquals(300L, AlarmPhrases.timer(n("start a 5 minute timer"))!!.seconds)
        assertEquals(1800L, AlarmPhrases.timer(n("half an hour timer"))!!.seconds)
        assertEquals(600L, AlarmPhrases.timer(n("10 minute ka timer laga do"))!!.seconds)
        assertEquals("pasta", AlarmPhrases.timer(n("set a timer for 12 minutes for pasta"))!!.label)
        assertEquals(90L, AlarmPhrases.timer(n("countdown 90 seconds"))!!.seconds)
        assertNull(AlarmPhrases.timer(n("timer")))
        assertNull(AlarmPhrases.timer(n("set alarm for 6 am")))
        assertNotNull(AlarmPhrases.bareTimer.match(n("start a timer")))
    }

    @Test fun reminders() {
        val r = AlarmPhrases.reminder(n("Remind me at 8 to drink water"))!!
        assertEquals("drink water", r.what)
        assertEquals(TimeOfDay(8, 0, ambiguous = true), r.whenSpec!!.time)

        val r2 = AlarmPhrases.reminder(n("remind me to call mom at 5 pm"))!!
        assertEquals("call mom", r2.what)
        assertEquals(TimeOfDay(17, 0), r2.whenSpec!!.time)

        val r3 = AlarmPhrases.reminder(n("remind me in 10 minutes to check the oven"))!!
        assertEquals("check the oven", r3.what)
        assertEquals(600L, r3.whenSpec!!.relativeSeconds)

        val r4 = AlarmPhrases.reminder(n("set a reminder for tomorrow at 9 to pay the bill"))!!
        assertEquals("pay the bill", r4.what)
        assertEquals(LocalDateTime.of(2026, 12, 13, 9, 0), r4.whenSpec!!.resolve(now))

        val r5 = AlarmPhrases.reminder(n("remind me about the meeting on monday at 10 am"))!!
        assertEquals("the meeting", r5.what)

        val r6 = AlarmPhrases.reminder(n("mujhe 8 baje paani peene ki yaad dilana"))!!
        assertEquals("paani peene", r6.what)
        assertEquals(TimeOfDay(8, 0, ambiguous = true), r6.whenSpec!!.time)

        val r7 = AlarmPhrases.reminder(n("remind me to take medicine"))!!
        assertEquals("take medicine", r7.what)
        assertNull(r7.whenSpec)

        assertEquals(ReminderRequest(null, null), AlarmPhrases.reminder(n("remind me")))
        assertNull(AlarmPhrases.reminder(n("call mom")))
    }

    @Test fun events() {
        val e = AlarmPhrases.event(n("add a meeting with Rahul tomorrow at 5 pm"))!!
        assertEquals("Meeting with rahul", e.title)
        assertEquals(LocalDateTime.of(2026, 12, 13, 17, 0), e.whenSpec!!.resolve(now))

        val e2 = AlarmPhrases.event(n("create an event called dentist on friday at 11 am for 30 minutes"))!!
        assertEquals("Dentist", e2.title)
        assertEquals(30L, e2.durationMinutes)
        assertEquals(LocalDateTime.of(2026, 12, 18, 11, 0), e2.whenSpec!!.resolve(now))

        val e3 = AlarmPhrases.event(n("add mom's birthday to my calendar on 25th december"))!!
        assertEquals("Mom's birthday", e3.title)
        assertNull(e3.whenSpec!!.time) // all-day

        val e4 = AlarmPhrases.event(n("schedule a meeting"))!!
        assertEquals("Meeting", e4.title)
        assertNull(e4.whenSpec)

        assertEquals("Call with the bank", AlarmPhrases.looseEvent(n("schedule a call with the bank tomorrow at 4 pm"))!!.title)
        assertNull(AlarmPhrases.looseEvent(n("schedule something")))
        assertNull(AlarmPhrases.event(n("call mom")))
    }
}
