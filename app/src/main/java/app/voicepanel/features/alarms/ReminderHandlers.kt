package app.voicepanel.features.alarms

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import java.time.LocalDateTime

private const val NO_CALENDAR = "I couldn't find a calendar app."

/**
 * "remind me at 8 to drink water", "remind me in 10 minutes to check the oven",
 * "mujhe 8 baje paani peene ki yaad dilana".
 *
 * No background service: within the next 24 hours the reminder is a labelled alarm (or a
 * labelled timer for "in 10 minutes"), which the Clock app rings even if Voice Panel is closed.
 * Further out it becomes a calendar event with a notification.
 */
object ReminderHandler : CommandHandler {
    override val id = "alarms.remind"
    override val examples = listOf("remind me at 8 to drink water", "remind me in 10 minutes to check the oven")

    override fun match(command: Command): Match? = AlarmPhrases.reminder(command.text)?.let { Match(1.0) }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val req = AlarmPhrases.reminder(command.text) ?: return CommandResult.Failure("Sorry, I didn't get that.")
        return complete(req, ctx)
    }

    /** Asks for whatever is missing, then sets the reminder. */
    private fun complete(req: ReminderRequest, ctx: HandlerContext): CommandResult = when {
        req.what == null -> CommandResult.FollowUp("What should I remind you about?") { a, c ->
            // The answer may carry the time too: "to drink water at 8".
            val (what, w) = AlarmPhrases.splitWhatWhen(a.text)
            complete(ReminderRequest(AlarmPhrases.cleanWhat(what) ?: a.text, req.whenSpec ?: w), c)
        }
        req.whenSpec == null -> CommandResult.FollowUp("When should I remind you?") { a, c ->
            val w = TimeParser.parseWhen(a.text)
            if (w == null) CommandResult.Failure("Sorry, I didn't catch a time. Try: remind me at 8 to ${req.what}.")
            else complete(req.copy(whenSpec = w), c)
        }
        else -> remind(req.what, req.whenSpec, ctx)
    }

    private fun remind(what: String, w: When, ctx: HandlerContext): CommandResult {
        val now = AlarmIntents.now()
        val at = w.resolve(now)
        if (!at.isAfter(now)) return CommandResult.Failure("That time has already passed.")
        val label = "Reminder: $what"
        val secs = w.relativeSeconds
        if (secs != null && secs <= 24 * 3600) {
            return launch(ctx, AlarmIntents.setTimer(secs.toInt(), label),
                "Okay, I'll remind you to $what in ${TimeParser.speakDuration(secs)}.")
        }
        if (!at.isAfter(now.plusHours(24))) {
            return launch(ctx, AlarmIntents.setAlarm(at.hour, at.minute, label),
                "Okay, I'll remind you to $what ${TimeParser.speakDateTime(at, now)}.")
        }
        return launch(ctx, AlarmIntents.insertEvent(what.replaceFirstChar { it.uppercase() }, at, null, 15),
            "That's more than a day away, so I've opened your calendar for ${TimeParser.speakDateTime(at, now)}. " +
                "Tap save to keep the reminder.", NO_CALENDAR)
    }
}

/** "add a meeting with Rahul tomorrow at 5", "add mom's birthday to my calendar on 25th December". */
object CalendarEventHandler : CommandHandler {
    override val id = "alarms.event"
    override val examples = listOf("add a meeting with Rahul tomorrow at 5 pm", "add dentist to my calendar on Friday at 11")

    override fun match(command: Command): Match? = when {
        AlarmPhrases.event(command.text) != null -> Match(1.0)
        AlarmPhrases.looseEvent(command.text) != null -> Match(0.8) // "schedule {anything} {when}"
        else -> null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val req = AlarmPhrases.event(command.text) ?: AlarmPhrases.looseEvent(command.text)
            ?: return CommandResult.Failure("Sorry, I didn't get that.")
        if (req.whenSpec == null) return CommandResult.FollowUp("When is ${req.title.lowercase()}?") { a, c ->
            val w = TimeParser.parseWhen(a.text)
            if (w == null) CommandResult.Failure("Sorry, I didn't catch a day or time.")
            else addEvent(req.copy(whenSpec = w), c)
        }
        return addEvent(req, ctx)
    }

    private fun addEvent(req: EventRequest, ctx: HandlerContext): CommandResult {
        val now = AlarmIntents.now()
        val w = req.whenSpec!!
        val allDay = w.time == null && !w.isRelative
        val at: LocalDateTime = w.resolve(now)
        val intent = if (allDay) AlarmIntents.insertEvent(req.title, null, at.toLocalDate(), 0)
        else AlarmIntents.insertEvent(req.title, at, null, req.durationMinutes ?: 60)
        val whenText = if (allDay) TimeParser.speakDateTime(at, now).substringBefore(" at ")
        else TimeParser.speakDateTime(at, now)
        return launch(ctx, intent, "Adding ${req.title} $whenText. Tap save in your calendar.", NO_CALENDAR)
    }
}
