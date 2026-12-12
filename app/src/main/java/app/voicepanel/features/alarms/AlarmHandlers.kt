package app.voicepanel.features.alarms

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.Template
import app.voicepanel.core.TemplateHandler
import java.time.DayOfWeek
import java.time.LocalTime

/** "alarm 6 every day" / "alarm 6 tomorrow" mean 6 AM: 4..11 without am/pm are taken as morning. */
private const val ALARM_MORNING_FROM = 4

private const val NO_CLOCK = "I couldn't find a clock app that takes alarms."

/** "alarm 6 am", "wake me up at 7:30", "set an alarm for 6 every weekday", "subah 5 baje ka alarm laga do". */
object SetAlarmHandler : CommandHandler {
    override val id = "alarms.set"
    override val examples = listOf("alarm 6 am", "wake me up at 7:30 every weekday", "subah 6 baje ka alarm laga do")

    override fun match(command: Command): Match? = when {
        AlarmPhrases.alarm(command.text) != null -> Match(1.0)
        AlarmPhrases.bareAlarm.match(command.text) != null -> Match(1.0)
        else -> null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val req = AlarmPhrases.alarm(command.text) ?: return askTime()
        return setAlarm(req, ctx)
    }

    private fun askTime(): CommandResult = CommandResult.FollowUp("For what time?") { answer, c ->
        val req = AlarmPhrases.alarmSpec(answer.text)
        if (req == null) CommandResult.Failure("Sorry, I didn't catch a time. Try: alarm 6 AM.")
        else setAlarm(req, c)
    }

    fun setAlarm(req: AlarmRequest, ctx: HandlerContext): CommandResult {
        val now = AlarmIntents.now()
        if (req.repeat.isNotEmpty()) {
            val t = req.whenSpec.time!!.guess(ALARM_MORNING_FROM)
            return launch(ctx, AlarmIntents.setAlarm(t.hour, t.minute, req.label, req.repeat),
                "Alarm set for ${TimeParser.speakTime(t)} ${speakDays(req.repeat)}.")
        }
        val at = req.whenSpec.resolve(now, morningFrom = ALARM_MORNING_FROM)
        if (!at.isAfter(now)) return CommandResult.Failure("That time has already passed.")
        if (at.isAfter(now.plusHours(24))) return CommandResult.Failure(
            "Alarms can only be set up to a day ahead. Say \"every ${dayName(at.dayOfWeek)}\" for a " +
                "repeating alarm, or ask me to remind you instead."
        )
        val label = req.label?.let { " for $it" } ?: ""
        return launch(ctx, AlarmIntents.setAlarm(at.hour, at.minute, req.label),
            "Alarm set ${TimeParser.speakDateTime(at, now)}$label.")
    }
}

/** "timer 10 minutes", "set a timer for an hour and a half", "10 minute ka timer laga do". */
object TimerHandler : CommandHandler {
    override val id = "alarms.timer"
    override val examples = listOf("timer 10 minutes", "set a timer for 12 minutes for pasta")

    override fun match(command: Command): Match? = when {
        AlarmPhrases.timer(command.text) != null -> Match(1.0)
        AlarmPhrases.bareTimer.match(command.text) != null -> Match(1.0)
        else -> null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val req = AlarmPhrases.timer(command.text)
            ?: return CommandResult.FollowUp("For how long?") { answer, c ->
                val r = AlarmPhrases.timerSpec(answer.text)
                if (r == null) CommandResult.Failure("Sorry, I didn't catch how long. Try: timer 10 minutes.")
                else startTimer(r, c)
            }
        return startTimer(req, ctx)
    }

    private fun startTimer(req: TimerRequest, ctx: HandlerContext): CommandResult {
        if (req.seconds > 24 * 3600) return CommandResult.Failure("Timers can be at most 24 hours.")
        val label = req.label?.let { " for $it" } ?: ""
        return launch(ctx, AlarmIntents.setTimer(req.seconds.toInt(), req.label),
            "Timer set for ${TimeParser.speakDuration(req.seconds)}$label.")
    }
}

object ShowAlarmsHandler : TemplateHandler(
    "(show|open|view|list|check|see) [(me|my|the|all|all my)] alarms",
    "what alarms (do i have|are set|have i set)",
    "[(mere|my)] alarms (dikhao|dikha do|batao)",
) {
    override val id = "alarms.show"
    override val examples = listOf("show my alarms")
    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        launch(ctx, AlarmIntents.showAlarms(), "Here are your alarms.")
}

object ShowTimersHandler : TemplateHandler(
    "(show|open|view|check|see) [(me|my|the|all|all my)] timers",
    "(show|open|check) [(my|the)] timer",
    "how much time is left [(on|in)] [(my|the)] timer",
) {
    override val id = "alarms.showTimers"
    override val examples = listOf("show my timers")
    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        launch(ctx, AlarmIntents.showTimers(), "Here are your timers.")
}

object StopTimerHandler : TemplateHandler(
    "(stop|cancel|dismiss|delete|remove|end) [(my|the|all)] timers",
    "(stop|cancel|dismiss|delete|remove|end) [(my|the)] timer",
    "timer (band karo|band kar do|hatao|cancel karo)",
) {
    override val id = "alarms.stopTimer"
    override val examples = listOf("stop the timer")
    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        launch(ctx, AlarmIntents.dismissTimer(), "Timer stopped.")
}

/** "cancel my 6 am alarm", "turn off all alarms", "delete the alarm". */
object CancelAlarmHandler : CommandHandler {
    override val id = "alarms.cancel"
    override val examples = listOf("cancel the 6 am alarm", "turn off all alarms")

    private const val VERB = "(cancel|delete|remove|turn off|switch off|dismiss|disable|stop|clear|hatao|band karo)"
    private val all = Template("$VERB all [(my|the)] alarms")
    private val withTime = listOf(
        Template("$VERB [(my|the)] {spec} alarm"),
        Template("$VERB [(my|the)] alarm (for|at|of) {spec}"),
        Template("{spec} [(ka|ki|wala)] alarm (hatao|band karo|cancel karo|hata do|band kar do)"),
    )
    private val plain = Template("$VERB [(my|the)] (alarm|alarms)")

    override fun match(command: Command): Match? {
        val t = command.text
        if (all.match(t) != null) return Match(1.0, mapOf("mode" to "all"))
        for (tpl in withTime) {
            val spec = tpl.match(t)?.get("spec") ?: continue
            val time = TimeParser.time(spec) ?: continue
            return Match(1.0, mapOf("mode" to "time", "hour" to "${time.hour}", "minute" to "${time.minute}",
                "ambiguous" to "${time.ambiguous}"))
        }
        if (plain.match(t) != null) return Match(1.0, mapOf("mode" to "ask"))
        return null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult = when (match["mode"]) {
        "all" -> launch(ctx, AlarmIntents.dismissAlarm(null, all = true), "Turning off all alarms.")
        "time" -> {
            val t = TimeOfDay(match["hour"]!!.toInt(), match["minute"]!!.toInt(), match["ambiguous"] == "true")
            val spoken = if (t.ambiguous) "${t.hour}:${"%02d".format(t.minute)}".removeSuffix(":00")
            else TimeParser.speakTime(LocalTime.of(t.hour, t.minute))
            launch(ctx, AlarmIntents.dismissAlarm(t, all = false), "Turning off the $spoken alarm.")
        }
        else -> launch(ctx, AlarmIntents.dismissAlarm(null, all = false), "Opening your alarms to turn one off.")
    }
}

internal fun launch(
    ctx: HandlerContext,
    intent: android.content.Intent,
    success: String,
    failure: String = NO_CLOCK,
): CommandResult = if (ctx.launch(intent)) CommandResult.Success(success) else CommandResult.Failure(failure)

internal fun dayName(d: DayOfWeek) = d.name.lowercase().replaceFirstChar { it.uppercase() }

internal fun speakDays(days: List<DayOfWeek>): String = when {
    days.size == 7 -> "every day"
    days.toSet() == DayOfWeek.values().take(5).toSet() -> "on weekdays"
    days.toSet() == setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> "on weekends"
    else -> "every " + days.joinToString(" and ") { dayName(it) }
}
