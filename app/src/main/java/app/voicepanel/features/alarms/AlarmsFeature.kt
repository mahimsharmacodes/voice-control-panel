package app.voicepanel.features.alarms

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature

/**
 * Alarms, timers and reminders: AlarmClock intents for alarms/timers, scheduled notifications for reminders.
 *
 * Owned by the "Alarms & reminders" work. Put every handler and helper for this feature in this
 * folder (features/alarms/) and list the handlers below. See README "Adding a handler".
 */
object AlarmsFeature : Feature {
    override val name = "Alarms & reminders"
    override fun handlers(): List<CommandHandler> = listOf(
        // TODO: add handlers, e.g. DialHandler,
    )
}
