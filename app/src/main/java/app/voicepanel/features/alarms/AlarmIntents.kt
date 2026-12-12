package app.voicepanel.features.alarms

import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** System intents used by this feature. All handled by the phone's Clock / Calendar apps. */
internal object AlarmIntents {

    /** Swappable for tests. */
    @Volatile var now: () -> LocalDateTime = { LocalDateTime.now() }

    fun setAlarm(hour: Int, minute: Int, message: String?, repeat: List<DayOfWeek> = emptyList()) =
        Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            message?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            if (repeat.isNotEmpty()) putExtra(AlarmClock.EXTRA_DAYS, ArrayList(repeat.map { calendarDay(it) }))
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }

    fun setTimer(seconds: Int, message: String?) =
        Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            message?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }

    fun showAlarms() = Intent(AlarmClock.ACTION_SHOW_ALARMS)
    fun showTimers() = Intent(AlarmClock.ACTION_SHOW_TIMERS)
    fun dismissTimer() = Intent(AlarmClock.ACTION_DISMISS_TIMER)

    /** [time] null: let the Clock app ask which one. [all]: every alarm. */
    fun dismissAlarm(time: TimeOfDay?, all: Boolean) = Intent(AlarmClock.ACTION_DISMISS_ALARM).apply {
        when {
            all -> putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_ALL)
            time != null -> {
                putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_TIME)
                if (time.ambiguous) {
                    putExtra(AlarmClock.EXTRA_HOUR, time.hour) // 1..12, Clock matches on the hour
                } else {
                    putExtra(AlarmClock.EXTRA_HOUR, if (time.hour % 12 == 0) 12 else time.hour % 12)
                    putExtra(AlarmClock.EXTRA_IS_PM, time.hour >= 12)
                }
                putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
            }
        }
    }

    /**
     * Opens the Calendar app's "new event" screen, filled in. Adding events silently would need
     * the calendar permission; this way the user just taps Save.
     */
    fun insertEvent(title: String, start: LocalDateTime?, allDay: LocalDate?, minutes: Long) =
        Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            val zone = ZoneId.systemDefault()
            if (allDay != null) {
                // Noon keeps the date right whether the app reads it as local time or UTC.
                val begin = allDay.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 24L * 3600 * 1000)
            } else if (start != null) {
                val begin = start.atZone(zone).toInstant().toEpochMilli()
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + minutes * 60_000)
            }
            putExtra(CalendarContract.Events.HAS_ALARM, 1)
        }

    /** java.util.Calendar day constants: SUNDAY = 1 .. SATURDAY = 7. */
    fun calendarDay(d: DayOfWeek): Int = d.value % 7 + 1
}
