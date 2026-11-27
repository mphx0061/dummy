package uk.ac.leeds.unileeds.logic

import uk.ac.leeds.unileeds.data.Slot
import uk.ac.leeds.unileeds.data.TeachingSession
import uk.ac.leeds.unileeds.data.fullName
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/** Pure timetable rules, kept separate from routes so they are easy to unit test. */
object TimetableLogic {

    /** The class happening at [now], if any. A class that starts exactly now counts as current. */
    fun current(sessions: List<TeachingSession>, now: LocalDateTime): TeachingSession? {
        val time = now.toLocalTime()
        return sessions
            .filter { it.day == now.dayOfWeek && !time.isBefore(it.start) && time.isBefore(it.end) }
            .minByOrNull { it.start }
    }

    /** The next class to start after [now], looking ahead up to a week (wrapping round to next week). */
    fun next(sessions: List<TeachingSession>, now: LocalDateTime): TeachingSession? {
        if (sessions.isEmpty()) return null
        val time = now.toLocalTime()
        val today = now.dayOfWeek
        val laterToday = sessions.filter { it.day == today && it.start.isAfter(time) }.minByOrNull { it.start }
        if (laterToday != null) return laterToday
        for (offset in 1L..7L) {
            val day = today.plus(offset)
            val first = sessions.filter { it.day == day }.minByOrNull { it.start }
            if (first != null) return first
        }
        return null
    }

    fun minutesLeft(session: TeachingSession, now: LocalDateTime): Long =
        Duration.between(now.toLocalTime(), session.end).toMinutes().coerceAtLeast(0)

    /** How far through the class we are, 0–100. */
    fun progressPercent(session: TeachingSession, now: LocalDateTime): Int {
        val total = Duration.between(session.start, session.end).toMinutes()
        if (total <= 0) return 0
        val done = Duration.between(session.start, now.toLocalTime()).toMinutes()
        return ((done * 100) / total).toInt().coerceIn(0, 100)
    }

    /** "Starts in 25 min" for later today, otherwise "Thursday at 09:00". */
    fun startsText(session: TeachingSession, now: LocalDateTime): String {
        if (session.day == now.dayOfWeek && session.start.isAfter(now.toLocalTime())) {
            val minutes = Duration.between(now.toLocalTime(), session.start).toMinutes()
            return if (minutes < 60) "Starts in $minutes min" else "Starts at ${session.startText}"
        }
        return "${session.day.fullName()} at ${session.startText}"
    }

    /** The most recent class today that has already finished (the one to rate). */
    fun lastFinishedToday(sessions: List<TeachingSession>, now: LocalDateTime): TeachingSession? {
        val time = now.toLocalTime()
        return sessions.filter { it.day == now.dayOfWeek && !it.end.isAfter(time) }.maxByOrNull { it.end }
    }

    fun overlaps(a: Slot, b: Slot): Boolean = a.day == b.day && a.start < b.end && b.start < a.end

    /** Returns every pair of items that overlap. Items are (id, slot). */
    fun clashes(items: List<Pair<String, Slot>>): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        for (i in items.indices) {
            for (j in i + 1 until items.size) {
                if (overlaps(items[i].second, items[j].second)) result.add(items[i].first to items[j].first)
            }
        }
        return result
    }

    /** Checks the times for a new personal event or a moved class. Returns an error message or null. */
    fun validateTimes(start: LocalTime?, end: LocalTime?, earliest: LocalTime, latest: LocalTime): String? = when {
        start == null || end == null -> "Enter a start and end time."
        !end.isAfter(start) -> "The end time must be after the start time."
        start.isBefore(earliest) || end.isAfter(latest) -> "Times must be between $earliest and $latest."
        else -> null
    }
}
