package app.voicepanel.features.alarms

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * Alarms, timers, reminders and calendar events, all through system intents
 * (AlarmClock and CalendarContract). Nothing runs in the background: the Clock and Calendar
 * apps do the ringing. Phrase understanding lives in [AlarmPhrases] and [TimeParser].
 */
object AlarmsFeature : Feature {
    override val name = "Alarms & reminders"
    override fun handlers(): List<CommandHandler> = listOf(
        SetAlarmHandler,
        TimerHandler,
        ReminderHandler,
        CalendarEventHandler,
        ShowAlarmsHandler,
        ShowTimersHandler,
        StopTimerHandler,
        CancelAlarmHandler,
    )
}
