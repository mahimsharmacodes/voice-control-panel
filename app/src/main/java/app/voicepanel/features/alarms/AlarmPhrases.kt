package app.voicepanel.features.alarms

import app.voicepanel.core.Template
import java.time.DayOfWeek

/**
 * Pure phrase understanding for the alarms feature: turns a normalized command into a request.
 * Handlers call these from match() (cheap, no I/O) and do the Android work in execute().
 */

data class AlarmRequest(
    val whenSpec: When,
    val label: String? = null,
    /** Days for a repeating alarm, empty for a one-off. */
    val repeat: List<DayOfWeek> = emptyList(),
)

data class TimerRequest(val seconds: Long, val label: String? = null)

/** [whenSpec] or [what] null means the user didn't say it yet; the handler asks. */
data class ReminderRequest(val what: String?, val whenSpec: When?)

data class EventRequest(val title: String, val whenSpec: When?, val durationMinutes: Long? = null)

object AlarmPhrases {

    private const val PARTICLE = "(ka|ki|ke)"
    private const val LAGA = "(laga|lagao|laga do|lagana|laga dena|set karo|set kar do|set kar dena|set karna|kar do)"
    private const val SET = "(set|create|add|make|put|keep|schedule|start)"

    // ---------------- alarms ----------------

    private val alarmTemplates = listOf(
        "[$SET] [(an|a|my|the|new)] alarm [(for|at|on)] {spec}",
        "$SET [(an|a|my)] {spec} alarm",
        "wake me [up] {spec}",
        "{spec} $PARTICLE alarm [$LAGA]",
        "{spec} alarm $LAGA",
        "alarm $LAGA {spec}",
        "mujhe {spec} (utha|utha dena|uthana|jaga|jaga dena|jagana|jaga do|utha do)",
    ).map { Template(it) }

    /** "set alarm" with nothing else: the handler asks for the time. */
    val bareAlarm = Template("[$SET] [(an|a|new)] alarm [$LAGA]")

    fun alarm(text: String): AlarmRequest? {
        for (t in alarmTemplates) {
            val spec = t.match(text)?.get("spec") ?: continue
            alarmSpec(spec)?.let { return it }
        }
        return null
    }

    private val labelWords = Regex(" (called|named|labelled|labeled|label|titled|saying) ")

    fun alarmSpec(input: String): AlarmRequest? {
        var spec = " $input "
        var label: String? = null
        labelWords.find(spec)?.let {
            label = spec.substring(it.range.last + 1).trim()
            spec = spec.substring(0, it.range.first) + " "
        }
        val (rest, repeat) = extractRepeat(spec.trim())
        val whenSpec = TimeParser.parseWhen(rest)
        if (whenSpec != null) return validAlarm(whenSpec, label, repeat)
        // "6 am for gym", "6 am to go running"
        val tokens = TimeParser.tokens(rest)
        for (i in tokens.indices.reversed()) {
            if (tokens[i] != "for" && tokens[i] != "to") continue
            val w = TimeParser.parseWhen(tokens.take(i)) ?: continue
            val lbl = tokens.drop(i + 1).joinToString(" ").ifEmpty { null }
            return validAlarm(w, label ?: lbl, repeat)
        }
        return null
    }

    private fun validAlarm(w: When, label: String?, repeat: List<DayOfWeek>): AlarmRequest? {
        if (w.time == null && !w.isRelative) return null // "alarm on friday" has no time
        if (repeat.isNotEmpty() && (w.isRelative || w.day != null)) return null
        return AlarmRequest(w, label?.takeIf { it.isNotBlank() }, repeat)
    }

    private val everyDay = DayOfWeek.values().toList()
    private val weekdaysOnly = everyDay.take(5)
    private val weekend = listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    private val repeatFixed = listOf(
        Regex("\\b(every ?day|daily|everyday|roz|rozana|har din|every morning|every night)\\b") to everyDay,
        Regex("\\b((on )?every weekday|(on )?weekdays|monday to friday)\\b") to weekdaysOnly,
        Regex("\\b((on )?every weekend|(on )?weekends)\\b") to weekend,
    )

    /** Pulls "every day", "on weekdays", "every monday and friday" out of [spec]. */
    fun extractRepeat(spec: String): Pair<String, List<DayOfWeek>> {
        for ((re, days) in repeatFixed) {
            re.find(spec)?.let { return clean(spec.removeRange(it.range)) to days }
        }
        // every monday and friday / on mondays / mondays / har somvar
        val t = TimeParser.tokens(spec)
        for (i in t.indices) {
            val lead = t[i] in setOf("every", "har", "on")
            var j = if (lead) i + 1 else i
            val days = mutableListOf<DayOfWeek>()
            var plural = false
            var end = j
            while (j < t.size) {
                if (days.isNotEmpty() && t[j] in setOf("and", "aur", "or")) { j++; continue }
                val d = TimeParser.weekday(t[j]) ?: break
                days += d; plural = plural || t[j].endsWith("s"); j++; end = j
            }
            if (days.isEmpty() || !(plural || (lead && t[i] != "on"))) continue
            return (t.take(i) + t.drop(end)).joinToString(" ") to days.distinct()
        }
        return spec to emptyList()
    }

    private fun clean(s: String) = s.replace(Regex("\\s+"), " ").trim()

    // ---------------- timers ----------------

    private val timerTemplates = listOf(
        "[$SET] [(a|an|the|new)] timer [(for|of|on)] {spec}",
        "$SET [(a|an)] {spec} timer",
        "{spec} [$PARTICLE] timer [(laga|lagao|laga do|lagana|set karo|set kar do|chalu karo|start karo|start)]",
        "[$SET] [(a|an)] countdown [(for|of)] {spec}",
        "timer $LAGA {spec}",
    ).map { Template(it) }

    val bareTimer = Template("[$SET] [(a|an|new)] timer [$LAGA]")

    fun timer(text: String): TimerRequest? {
        for (t in timerTemplates) {
            val spec = t.match(text)?.get("spec") ?: continue
            timerSpec(spec)?.let { return it }
        }
        return null
    }

    fun timerSpec(spec: String): TimerRequest? {
        TimeParser.duration(spec)?.let { return TimerRequest(it) }
        val tokens = TimeParser.tokens(spec)
        // "10 minutes for pasta" / "10 minutes called pasta"
        for (i in tokens.indices.reversed()) {
            if (tokens[i] !in setOf("for", "called", "named", "to")) continue
            val d = TimeParser.duration(tokens.take(i)) ?: continue
            return TimerRequest(d, tokens.drop(i + 1).joinToString(" ").ifEmpty { null })
        }
        return null
    }

    // ---------------- reminders ----------------

    private val reminderPrefix = Regex(
        "^(remind me|(set|create|add|make|put) (a |an |new )*reminders?( for me)?|new reminder|reminder)( (that|to|about|of|for))?\\b"
    )
    private val hinglishSuffix = Regex(
        "\\b(yaad (dilana|dila dena|dilao|dila do|dilaana|dila diyo)|remind (karna|kar dena|karo|kar do))$"
    )

    fun reminder(text: String): ReminderRequest? {
        val rest: String = when {
            reminderPrefix.containsMatchIn(text) -> text.replaceFirst(reminderPrefix, "")
            hinglishSuffix.containsMatchIn(text) ->
                text.replace(hinglishSuffix, "").trim().removePrefix("mujhe ").removePrefix("mujhko ")
            else -> return null
        }.trim()
        if (rest.isEmpty()) return ReminderRequest(null, null)
        val (what, w) = splitWhatWhen(rest)
        return ReminderRequest(cleanWhat(what), w)
    }

    /** Finds the longest time phrase at the end (preferred) or start of [text]. */
    fun splitWhatWhen(text: String): Pair<String, When?> {
        val t = TimeParser.tokens(text)
        for (k in t.size downTo 1) {
            TimeParser.parseWhen(t.takeLast(k))?.let { return t.dropLast(k).joinToString(" ") to it }
            TimeParser.parseWhen(t.take(k))?.let { return t.drop(k).joinToString(" ") to it }
        }
        return text to null
    }

    private val leadingJunk = Regex(
        "^((to|that|about|of|for|ki|ke|ka|ko|i have to|i need to|i must|i should|i want to|that i have to|that i need to|that i should)\\b ?)+"
    )
    private val trailingJunk = Regex("( (ki|ke|ka|ko|ke liye|at|on|by|to|that))+$")

    fun cleanWhat(s: String): String? =
        s.trim().replace(leadingJunk, "").replace(trailingJunk, "").trim().ifEmpty { null }

    // ---------------- calendar events ----------------

    private const val KIND = "(event|meeting|appointment|calendar event|calendar entry)"
    private val eventTemplates = listOf(
        "$SET [(a|an|the|new)] $KIND [{spec}]",
        "(add|put|save|write) {spec} (to|in|on|into) [(my|the)] calendar [{more}]",
        "(add|put|save|write) (to|in|on|into) [(my|the)] calendar {spec}",
        "calendar (mein|me|par|pe) {spec} (add|daalo|dalo|add karo|add kar do|daal do|likh do|likho)",
    ).map { Template(it) }

    fun event(text: String): EventRequest? {
        for (t in eventTemplates) {
            val slots = t.match(text) ?: continue
            val kind = Regex("^\\S+ (?:(?:a|an|the|new) )?(event|meeting|appointment)\\b").find(text)?.groupValues?.get(1)
            val spec = (slots["spec"] ?: "") + (slots["more"]?.let { " $it" } ?: "")
            eventSpec(spec, kind)?.let { return it }
        }
        return null
    }

    /** "schedule {spec}" is a looser form; only accepted when a day or time is present. */
    private val scheduleTemplate = Template("schedule [(a|an)] {spec}")

    fun looseEvent(text: String): EventRequest? {
        val spec = scheduleTemplate.match(text)?.get("spec") ?: return null
        return eventSpec(spec, null)?.takeIf { it.whenSpec != null && !it.whenSpec.isRelative }
    }

    fun eventSpec(spec: String, kind: String?): EventRequest? {
        var t = TimeParser.tokens(spec)
        // "for 2 hours" / "for half an hour": event length.
        var minutes: Long? = null
        loop@ for (i in t.indices) {
            if (t[i] != "for" && t[i] != "lasting") continue
            for (j in t.size downTo i + 2) {
                val d = TimeParser.duration(t.subList(i + 1, j)) ?: continue
                minutes = d / 60
                t = t.take(i) + t.drop(j)
                break@loop
            }
        }
        val (rawTitle, w) = splitWhatWhen(t.joinToString(" "))
        if (w != null && w.isRelative && kind == null) return null
        var title = rawTitle.trim()
            .replace(Regex("^((called|named|titled|about|for|on|to|ki|ka)\\b ?)+"), "")
            .replace(trailingJunk, "").trim()
        if (kind != null && kind != "event" && (title.isEmpty() || title.startsWith("with "))) {
            title = (kind + " " + title).trim()
        }
        if (title.isEmpty()) title = kind ?: return null
        return EventRequest(title.replaceFirstChar { it.uppercase() }, w, minutes?.takeIf { it > 0 })
    }
}
