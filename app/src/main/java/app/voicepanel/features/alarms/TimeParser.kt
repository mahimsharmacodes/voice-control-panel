package app.voicepanel.features.alarms

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Pure, on-device parsing of spoken times, dates and durations (English + Roman Hinglish).
 * Works on text already passed through TextNormalizer (lowercase, no punctuation except ' and :).
 *
 * No Android imports here, so it is cheap to call from match() and easy to unit test.
 */

/**
 * A clock time. [ambiguous] means no am/pm was said ("at 6"): [hour] is then 1..12 and the
 * caller picks between hour % 12 and hour % 12 + 12.
 */
data class TimeOfDay(val hour: Int, val minute: Int, val ambiguous: Boolean = false) {
    fun candidates(): List<LocalTime> =
        if (!ambiguous) listOf(LocalTime.of(hour, minute))
        else listOf(LocalTime.of(hour % 12, minute), LocalTime.of(hour % 12 + 12, minute))

    /**
     * Best single guess for a time on a given day: [morningFrom]..11 is morning, otherwise
     * afternoon/evening. Meetings use 7 ("at 3" = 3 PM); alarms use 4 ("at 6" = 6 AM).
     */
    fun guess(morningFrom: Int = 7): LocalTime = when {
        !ambiguous -> LocalTime.of(hour, minute)
        hour in morningFrom..11 -> LocalTime.of(hour, minute)
        else -> LocalTime.of(hour % 12 + 12, minute)
    }
}

sealed class DayRef {
    data class Offset(val days: Int) : DayRef()
    data class Weekday(val day: DayOfWeek) : DayRef()
    data class Date(val month: Int, val day: Int) : DayRef()
}

/** "in 10 minutes" ([relativeSeconds]), or a [day] and/or [time]. */
data class When(
    val day: DayRef? = null,
    val time: TimeOfDay? = null,
    val relativeSeconds: Long? = null,
) {
    val isRelative get() = relativeSeconds != null

    /**
     * The moment this refers to, strictly after [now] where possible.
     * [defaultTime] is used when only a day was said ("remind me tomorrow").
     */
    fun resolve(
        now: LocalDateTime,
        defaultTime: LocalTime = LocalTime.of(9, 0),
        morningFrom: Int = 7,
    ): LocalDateTime {
        relativeSeconds?.let { return now.plusSeconds(it) }
        val today = now.toLocalDate()
        if (day == null) {
            val t = time ?: return now.toLocalDate().atTime(defaultTime)
            // Next occurrence of any candidate (today, else tomorrow).
            val todays = t.candidates().map { today.atTime(it) }.filter { it.isAfter(now) }.minOrNull()
            return todays ?: t.candidates().map { today.plusDays(1).atTime(it) }.min()
        }
        val clock = time?.guess(morningFrom) ?: defaultTime
        return when (day) {
            is DayRef.Offset -> {
                val date = today.plusDays(day.days.toLong())
                // "today at 6" said at 3 pm means 6 pm.
                if (day.days == 0 && time != null && time.ambiguous) {
                    time.candidates().map { date.atTime(it) }.firstOrNull { it.isAfter(now) }
                        ?: date.atTime(clock)
                } else date.atTime(clock)
            }
            is DayRef.Weekday -> {
                var date = today.plusDays(((day.day.value - today.dayOfWeek.value + 7) % 7).toLong())
                if (!date.atTime(clock).isAfter(now)) date = date.plusDays(7)
                date.atTime(clock)
            }
            is DayRef.Date -> {
                var date = safeDate(today.year, day.month, day.day)
                if (date.atTime(clock).isBefore(now) && date.isBefore(today)) date = safeDate(today.year + 1, day.month, day.day)
                date.atTime(clock)
            }
        }
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate =
        LocalDate.of(year, month, 1).let { it.withDayOfMonth(minOf(day, it.lengthOfMonth())) }
}

object TimeParser {

    // ---------- numbers ----------

    private val units = mapOf(
        "zero" to 0, "oh" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11,
        "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16,
        "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
        // Hinglish
        "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "chaar" to 4, "paanch" to 5, "panch" to 5,
        "chhe" to 6, "che" to 6, "saat" to 7, "aath" to 8, "nau" to 9, "das" to 10, "gyarah" to 11,
        "barah" to 12, "baarah" to 12, "pandrah" to 15, "bees" to 20, "tees" to 30, "pachas" to 50,
        "pachaas" to 50,
    )
    private val tens = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fourty" to 40, "fifty" to 50)

    /** A number at [i]: digits, "five", "twenty five". Returns (value, tokens used). */
    fun number(t: List<String>, i: Int): Pair<Int, Int>? {
        val w = t.getOrNull(i) ?: return null
        w.toIntOrNull()?.let { return it to 1 }
        Regex("^(\\d+)(st|nd|rd|th)$").matchEntire(w)?.let { return it.groupValues[1].toInt() to 1 }
        units[w]?.let { return it to 1 }
        tens[w]?.let { base ->
            val next = t.getOrNull(i + 1)?.let { units[it] }
            return if (next != null && next in 1..9) (base + next) to 2 else base to 1
        }
        return null
    }

    // ---------- durations ----------

    private val unitSeconds = mapOf(
        "second" to 1L, "seconds" to 1L, "sec" to 1L, "secs" to 1L, "s" to 1L,
        "minute" to 60L, "minutes" to 60L, "min" to 60L, "mins" to 60L, "minat" to 60L, "minute's" to 60L,
        "hour" to 3600L, "hours" to 3600L, "hr" to 3600L, "hrs" to 3600L, "ghanta" to 3600L,
        "ghante" to 3600L, "ghanton" to 3600L,
    )

    /** "10 minutes", "an hour and a half", "1 hour 30 minutes", "dedh ghanta". Seconds, or null. */
    fun duration(text: String): Long? = duration(tokens(text))

    fun duration(t: List<String>): Long? {
        if (t.isEmpty()) return null
        var i = 0
        var total = 0L
        var parts = 0
        while (i < t.size) {
            if (parts > 0 && (t[i] == "and" || t[i] == "aur")) { i++; continue }
            // half an hour / aadha ghanta
            if (t[i] == "half" || t[i] == "aadha" || t[i] == "adha") {
                var j = i + 1
                if (t.getOrNull(j) == "an" || t.getOrNull(j) == "a") j++
                val u = t.getOrNull(j)?.let { unitSeconds[it] } ?: return null
                total += u / 2; i = j + 1; parts++; continue
            }
            if (t[i] == "a" && t.getOrNull(i + 1) == "half" && parts > 0) { // "an hour and a half"
                total += lastUnit(t, i) / 2; i += 2; continue
            }
            if (t[i] == "quarter" || (t[i] == "a" && t.getOrNull(i + 1) == "quarter")) {
                var j = if (t[i] == "a") i + 2 else i + 1
                if (t.getOrNull(j) == "of") j++
                if (t.getOrNull(j) == "an" || t.getOrNull(j) == "a") j++
                if (t.getOrNull(j) != "hour") return null
                total += 900; i = j + 1; parts++; continue
            }
            val fraction = mapOf("dedh" to 1.5, "dhai" to 2.5, "dhaai" to 2.5)[t[i]]
            val (n, used) = when {
                fraction != null -> 0 to 1
                t[i] == "a" || t[i] == "an" -> 1 to 1
                else -> number(t, i) ?: return null
            }
            var j = i + used
            var value = fraction ?: n.toDouble()
            // "one and a half hours"
            if (t.getOrNull(j) == "and" && t.getOrNull(j + 1) == "a" && t.getOrNull(j + 2) == "half") {
                value += 0.5; j += 3
            }
            val u = t.getOrNull(j)?.let { unitSeconds[it] } ?: return null
            total += (value * u).toLong(); i = j + 1; parts++
        }
        return if (parts > 0 && total > 0) total else null
    }

    private fun lastUnit(t: List<String>, before: Int): Long {
        for (k in before - 1 downTo 0) unitSeconds[t[k]]?.let { return it }
        return 0
    }

    // ---------- times of day ----------

    private enum class Period { AM, PM, NIGHT }

    private val leadingPeriods = mapOf(
        "subah" to Period.AM, "subha" to Period.AM, "savere" to Period.AM, "sawere" to Period.AM,
        "dopahar" to Period.PM, "dopehar" to Period.PM, "shaam" to Period.PM, "sham" to Period.PM,
        "raat" to Period.NIGHT, "rat" to Period.NIGHT,
    )

    private val englishPeriods = mapOf(
        "morning" to Period.AM, "afternoon" to Period.PM, "evening" to Period.PM, "night" to Period.NIGHT,
    )

    private val trailingPeriods: List<Pair<List<String>, Period?>> = listOf(
        listOf("in", "the", "morning") to Period.AM, listOf("in", "the", "afternoon") to Period.PM,
        listOf("in", "the", "evening") to Period.PM, listOf("at", "night") to Period.NIGHT,
        listOf("tonight") to Period.NIGHT,
        listOf("morning") to Period.AM, listOf("afternoon") to Period.PM, listOf("evening") to Period.PM,
        listOf("night") to Period.NIGHT,
        listOf("a", "m") to Period.AM, listOf("p", "m") to Period.PM, listOf("am") to Period.AM,
        listOf("pm") to Period.PM,
        listOf("o'clock") to null, listOf("o", "clock") to null, listOf("oclock") to null,
        listOf("baje") to null, listOf("bje") to null,
    )

    /** Default clock time for a bare period: "tomorrow morning", "tonight". */
    private fun periodDefault(p: Period) = when (p) {
        Period.AM -> TimeOfDay(9, 0); Period.PM -> TimeOfDay(18, 0); Period.NIGHT -> TimeOfDay(21, 0)
    }

    /** "6", "6 am", "6:30 pm", "six thirty", "half past 6", "quarter to 7", "subah 6 baje", "noon". */
    fun time(text: String): TimeOfDay? = time(tokens(text))

    fun time(input: List<String>): TimeOfDay? {
        var t = input
        while (t.isNotEmpty() && t[0] in setOf("at", "by", "around", "about", "for")) t = t.drop(1)
        var period: Period? = null
        leadingPeriods[t.firstOrNull()]?.let { period = it; t = t.drop(1) }
        // "evening at 7", "in the morning at 6"
        if (t.firstOrNull() == "in" && t.getOrNull(1) == "the") t = t.drop(2)
        englishPeriods[t.firstOrNull()]?.let { period = it; t = t.drop(1) }
        if (period != null && t.firstOrNull() in setOf("at", "around", "by")) t = t.drop(1)
        // Strip trailing period / filler words, possibly several ("6 baje subah", "6 o'clock in the morning").
        var changed = true
        while (changed && t.isNotEmpty()) {
            changed = false
            for ((words, p) in trailingPeriods) {
                if (t.size >= words.size && t.takeLast(words.size) == words) {
                    t = t.dropLast(words.size); if (p != null) period = p; changed = true; break
                }
            }
            leadingPeriods[t.lastOrNull()]?.let { period = it; t = t.dropLast(1); changed = true }
        }
        if (t.isEmpty()) return period?.let { periodDefault(it) }
        if (t.size == 1 && (t[0] == "noon" || t[0] == "midday")) return TimeOfDay(12, 0)
        if (t.size == 1 && t[0] == "midnight") return TimeOfDay(0, 0)

        val (h, m) = clock(t) ?: return null
        return applyPeriod(h, m, period)
    }

    private fun applyPeriod(h: Int, m: Int, p: Period?): TimeOfDay? {
        if (m !in 0..59) return null
        if (p == null) {
            return when (h) {
                in 1..12 -> TimeOfDay(h, m, ambiguous = true)
                0, in 13..23 -> TimeOfDay(h, m)
                24 -> if (m == 0) TimeOfDay(0, 0) else null
                else -> null
            }
        }
        if (h > 12) return if (h <= 23 && p != Period.AM) TimeOfDay(h, m) else null // "18:30 pm" is fine
        if (h == 0) return TimeOfDay(0, m)
        val hour = when (p) {
            Period.AM -> h % 12
            Period.PM -> h % 12 + 12
            Period.NIGHT -> if (h == 12 || h < 4) h % 12 else h % 12 + 12
        }
        return TimeOfDay(hour, m)
    }

    /** Hour and minute from the core tokens (no am/pm words). Hour may be 0..24 here. */
    private fun clock(t: List<String>): Pair<Int, Int>? {
        // 6:30
        if (t.size == 1) Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(t[0])?.let {
            return it.groupValues[1].toInt() to it.groupValues[2].toInt()
        }
        // 630 / 1830
        if (t.size == 1) Regex("^(\\d{1,2})(\\d{2})$").matchEntire(t[0])?.let {
            val h = it.groupValues[1].toInt(); val m = it.groupValues[2].toInt()
            if (h in 0..23 && m in 0..59) return h to m
        }
        // saade 6 = 6:30, sawa 6 = 6:15, paune 7 = 6:45
        when (t[0]) {
            "saade", "sade", "saadhe" -> hourOnly(t, 1)?.let { return it to 30 }
            "sawa", "sava" -> hourOnly(t, 1)?.let { return it to 15 }
            "paune", "pone" -> hourOnly(t, 1)?.let { return (if (it == 1) 12 else it - 1) to 45 }
        }
        // half past 6 / quarter past 6 / quarter to 7 / 10 past 6 / 20 minutes to 7
        relative(t)?.let { return it }
        // 6 / six / 6 30 / six thirty / 7 oh 5
        val (h, hu) = number(t, 0) ?: return null
        if (hu == t.size) return h to 0
        if (t.getOrNull(hu) == "oh" || t.getOrNull(hu) == "o") {
            val (m, mu) = number(t, hu + 1) ?: return null
            return if (m in 0..9 && hu + 1 + mu == t.size) h to m else null
        }
        val (m, mu) = number(t, hu) ?: return null
        if (hu + mu != t.size) return null
        if (m !in 0..59 || h > 24) return null
        // "6 30" style only if the minute was two digits or a word (not "6 5").
        if (t[hu].toIntOrNull() != null && t[hu].length != 2) return null
        return h to m
    }

    private fun hourOnly(t: List<String>, i: Int): Int? {
        val (h, u) = number(t, i) ?: return null
        return if (i + u == t.size && h in 1..12) h else null
    }

    private fun relative(t: List<String>): Pair<Int, Int>? {
        val joiner = t.indexOfFirst { it == "past" || it == "to" || it == "after" }
        if (joiner <= 0) return null
        var left = t.subList(0, joiner).toMutableList()
        if (left.lastOrNull() in setOf("minutes", "minute", "mins", "min")) left = left.dropLast(1).toMutableList()
        if (left.firstOrNull() == "a" && left.size > 1) left = left.drop(1).toMutableList()
        val mins = when (left) {
            listOf("half") -> 30
            listOf("quarter") -> 15
            else -> number(left, 0)?.takeIf { it.second == left.size }?.first ?: return null
        }
        if (mins !in 1..59) return null
        val h = hourOnly(t, joiner + 1) ?: return null
        return if (t[joiner] == "to") (if (h == 1) 12 else h - 1) to (60 - mins) else h to mins
    }

    // ---------- days ----------

    private val weekdays = mapOf(
        "monday" to DayOfWeek.MONDAY, "tuesday" to DayOfWeek.TUESDAY, "wednesday" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "friday" to DayOfWeek.FRIDAY, "saturday" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY,
        "somvar" to DayOfWeek.MONDAY, "mangalvar" to DayOfWeek.TUESDAY, "budhvar" to DayOfWeek.WEDNESDAY,
        "guruvar" to DayOfWeek.THURSDAY, "shukravar" to DayOfWeek.FRIDAY, "shanivar" to DayOfWeek.SATURDAY,
        "ravivar" to DayOfWeek.SUNDAY, "itvar" to DayOfWeek.SUNDAY,
    )

    private val months = mapOf(
        "january" to 1, "jan" to 1, "february" to 2, "feb" to 2, "march" to 3, "mar" to 3, "april" to 4,
        "apr" to 4, "may" to 5, "june" to 6, "jun" to 6, "july" to 7, "jul" to 7, "august" to 8, "aug" to 8,
        "september" to 9, "sept" to 9, "sep" to 9, "october" to 10, "oct" to 10, "november" to 11,
        "nov" to 11, "december" to 12, "dec" to 12,
    )

    fun weekday(word: String): DayOfWeek? = weekdays[word] ?: weekdays[word.removeSuffix("s")]

    /** A day phrase that is exactly [t]: "tomorrow", "on friday", "next monday", "25th december". */
    fun day(input: List<String>): DayRef? {
        var t = input
        while (t.isNotEmpty() && t[0] in setOf("on", "this", "next", "coming", "the")) t = t.drop(1)
        if (t.lastOrNull() == "ko") t = t.dropLast(1)
        when (t) {
            listOf("today"), listOf("aaj"), listOf("tonight") -> return DayRef.Offset(0)
            listOf("tomorrow"), listOf("kal") -> return DayRef.Offset(1)
            listOf("day", "after", "tomorrow"), listOf("parso"), listOf("parson") -> return DayRef.Offset(2)
        }
        if (t.size == 1) weekday(t[0])?.let { return DayRef.Weekday(it) }
        // 25 december / 25th of december
        if (t.size in 2..3) {
            val (d, used) = number(t, 0) ?: (null to 0)
            if (d != null) {
                var j = used
                if (t.getOrNull(j) == "of") j++
                val m = t.getOrNull(j)?.let { months[it] }
                if (m != null && j + 1 == t.size && d in 1..31) return DayRef.Date(m, d)
            }
            // december 25 / december the 25th
            val m = months[t[0]]
            if (m != null) {
                var j = 1
                if (t.getOrNull(j) == "the") j++
                val (d2, u2) = number(t, j) ?: return null
                if (j + u2 == t.size && d2 in 1..31) return DayRef.Date(m, d2)
            }
        }
        return null
    }

    // ---------- whole "when" phrases ----------

    private val relLead = setOf("in", "after")
    // TextNormalizer strips a trailing "now", so "from now" may arrive as "from".
    private val relTrail = listOf(listOf("from", "now"), listOf("from"), listOf("later"), listOf("baad"), listOf("ke", "baad"),
        listOf("mein"), listOf("me"))

    /**
     * Parses a phrase that is entirely a time reference: "at 6 pm", "tomorrow at 9",
     * "in 10 minutes", "on friday", "kal subah 6 baje", "6 pm tomorrow". Null if anything is left over.
     */
    fun parseWhen(text: String): When? = parseWhen(tokens(text))

    fun parseWhen(input: List<String>): When? {
        if (input.isEmpty()) return null
        var t = input
        // Relative: "in 10 minutes", "10 minutes from now", "10 minute baad"
        if (t[0] in relLead) duration(t.drop(1))?.let { return When(relativeSeconds = it) }
        for (trail in relTrail) {
            if (t.size > trail.size && t.takeLast(trail.size) == trail) {
                duration(t.dropLast(trail.size))?.let { return When(relativeSeconds = it) }
            }
        }
        if (t[0] in setOf("at", "by", "around")) t = t.drop(1)
        // Day only, time only
        time(t)?.let { return When(time = it) }
        day(t)?.let { return When(day = it, time = tonightTime(t, null)) }
        // A day phrase somewhere (start, end or middle: "7 tomorrow morning"), time in the rest.
        for (n in minOf(t.size - 1, 5) downTo 1) {
            for (i in 0..t.size - n) {
                val dayTokens = t.subList(i, i + n)
                val d = day(dayTokens) ?: continue
                val rest = t.take(i) + t.drop(i + n)
                time(rest)?.let { return When(day = d, time = tonightTime(dayTokens, it)) }
            }
        }
        return null
    }

    /** "tonight" is both a day and a period: make its time PM. */
    private fun tonightTime(dayTokens: List<String>, time: TimeOfDay?): TimeOfDay? {
        if ("tonight" !in dayTokens) return time
        if (time == null) return TimeOfDay(21, 0)
        return if (time.ambiguous) applyPeriod(time.hour, time.minute, Period.NIGHT) else time
    }

    fun tokens(text: String): List<String> =
        text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    // ---------- speaking ----------

    fun speakTime(t: LocalTime): String {
        val h = if (t.hour % 12 == 0) 12 else t.hour % 12
        val ampm = if (t.hour < 12) "AM" else "PM"
        return if (t.minute == 0) "$h $ampm" else "$h:${"%02d".format(t.minute)} $ampm"
    }

    fun speakDateTime(dt: LocalDateTime, now: LocalDateTime): String {
        val days = ChronoUnit.DAYS.between(now.toLocalDate(), dt.toLocalDate())
        val day = when (days) {
            0L -> "today"
            1L -> "tomorrow"
            in 2L..6L -> "on " + dt.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
            else -> "on " + dt.month.name.lowercase().replaceFirstChar { it.uppercase() } + " " + dt.dayOfMonth
        }
        return "$day at ${speakTime(dt.toLocalTime())}"
    }

    fun speakDuration(seconds: Long): String {
        val h = seconds / 3600; val m = (seconds % 3600) / 60; val s = seconds % 60
        val parts = mutableListOf<String>()
        if (h > 0) parts += plural(h, "hour")
        if (m > 0) parts += plural(m, "minute")
        if (s > 0) parts += plural(s, "second")
        return parts.joinToString(" ")
    }

    private fun plural(n: Long, unit: String) = if (n == 1L) "1 $unit" else "$n $unit" + "s"
}
