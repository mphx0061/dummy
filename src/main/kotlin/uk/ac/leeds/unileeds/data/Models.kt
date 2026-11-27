package uk.ac.leeds.unileeds.data

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
val POSTED: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.UK)

fun DayOfWeek.fullName(): String = getDisplayName(TextStyle.FULL, Locale.UK)
fun DayOfWeek.shortName(): String = getDisplayName(TextStyle.SHORT, Locale.UK)

enum class Role { STUDENT, LECTURER, IT }

data class User(val id: String, val name: String, val role: Role) {
    val student: Boolean get() = role == Role.STUDENT
    val lecturer: Boolean get() = role == Role.LECTURER
    val itStaff: Boolean get() = role == Role.IT
    val roleLabel: String
        get() = when (role) {
            Role.STUDENT -> "Student"
            Role.LECTURER -> "Lecturer"
            Role.IT -> "IT Services"
        }
}

/** A start and end time on one weekday. Used for lectures and personal events. */
data class Slot(val day: DayOfWeek, val start: LocalTime, val end: LocalTime)

/** A weekly timetabled class (lecture, lab, seminar...). */
data class TeachingSession(
    val id: String,
    val moduleCode: String,
    val moduleName: String,
    val type: String,
    val day: DayOfWeek,
    val start: LocalTime,
    val end: LocalTime,
    val roomCode: String,
    val lecturerId: String,
    val changed: Boolean,
    val previous: String,
    val note: String,
) {
    val dayName: String get() = day.fullName()
    val dayShort: String get() = day.shortName()
    val startText: String get() = start.format(HHMM)
    val endText: String get() = end.format(HHMM)
    val timeText: String get() = "$startText–$endText"
    val slot: Slot get() = Slot(day, start, end)
}

data class Room(
    val code: String,
    val name: String,
    val building: String,
    val signName: String,
    val floor: String,
    val directions: List<String>,
)

/** Something a student adds to their own week: a work shift, the school run... */
data class PersonalEvent(
    val id: String,
    val userId: String,
    val title: String,
    val tag: String,
    val colour: String,
    val day: DayOfWeek,
    val start: LocalTime,
    val end: LocalTime,
) {
    val dayName: String get() = day.fullName()
    val timeText: String get() = "${start.format(HHMM)}–${end.format(HHMM)}"
    val slot: Slot get() = Slot(day, start, end)
}

data class Alert(
    val id: String,
    val title: String,
    val service: String,
    val severity: String,
    val message: String,
    val guideId: String,
    val audience: String,
    val active: Boolean,
    val postedAt: LocalDateTime,
) {
    val postedText: String get() = postedAt.format(POSTED)
    val hasGuide: Boolean get() = guideId.isNotBlank()
}

data class Guide(
    val id: String,
    val title: String,
    val category: String,
    val summary: String,
    val steps: List<String>,
)

data class Announcement(
    val id: String,
    val moduleCode: String,
    val title: String,
    val body: String,
    val author: String,
    val postedAt: LocalDateTime,
) {
    val postedText: String get() = postedAt.format(POSTED)
    val preview: String get() = if (body.length > 160) body.take(157).trimEnd() + "…" else body
}
