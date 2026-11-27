package uk.ac.leeds.unileeds

import uk.ac.leeds.unileeds.data.Slot
import uk.ac.leeds.unileeds.data.TeachingSession
import uk.ac.leeds.unileeds.logic.TimetableLogic
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.TUESDAY
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimetableLogicTest {

    private fun session(id: String, day: DayOfWeek, start: String, end: String) = TeachingSession(
        id = id, moduleCode = "M$id", moduleName = "Module $id", type = "Lecture", day = day,
        start = LocalTime.parse(start), end = LocalTime.parse(end), roomCode = "R1", lecturerId = "l1",
        changed = false, previous = "", note = "",
    )

    // 2026-11-24 is a Tuesday, 2026-11-27 a Friday.
    private fun tuesdayAt(time: String) = LocalDateTime.of(2026, 11, 24, 0, 0).with(LocalTime.parse(time))
    private fun fridayAt(time: String) = LocalDateTime.of(2026, 11, 27, 0, 0).with(LocalTime.parse(time))

    private val week = listOf(
        session("1", MONDAY, "09:00", "10:00"),
        session("2", TUESDAY, "10:00", "11:00"),
        session("3", TUESDAY, "13:00", "14:00"),
        session("4", FRIDAY, "10:00", "11:00"),
    )

    @Test
    fun `current is the class running now`() {
        assertEquals("2", TimetableLogic.current(week, tuesdayAt("10:30"))?.id)
    }

    @Test
    fun `a class starting exactly now is current, one ending now is not`() {
        assertEquals("2", TimetableLogic.current(week, tuesdayAt("10:00"))?.id)
        assertNull(TimetableLogic.current(week, tuesdayAt("11:00")))
    }

    @Test
    fun `no current class between classes`() {
        assertNull(TimetableLogic.current(week, tuesdayAt("12:00")))
    }

    @Test
    fun `next is later today when there is one`() {
        assertEquals("3", TimetableLogic.next(week, tuesdayAt("10:30"))?.id)
    }

    @Test
    fun `next wraps round to next week after the last class`() {
        assertEquals("1", TimetableLogic.next(week, fridayAt("12:00"))?.id)
    }

    @Test
    fun `next is null with an empty timetable`() {
        assertNull(TimetableLogic.next(emptyList(), tuesdayAt("10:00")))
    }

    @Test
    fun `minutes left and progress`() {
        val s = week[1]
        assertEquals(30, TimetableLogic.minutesLeft(s, tuesdayAt("10:30")))
        assertEquals(50, TimetableLogic.progressPercent(s, tuesdayAt("10:30")))
    }

    @Test
    fun `starts text for later today and another day`() {
        assertEquals("Starts at 13:00", TimetableLogic.startsText(week[2], tuesdayAt("10:30")))
        assertEquals("Starts in 30 min", TimetableLogic.startsText(week[2], tuesdayAt("12:30")))
        assertEquals("Friday at 10:00", TimetableLogic.startsText(week[3], tuesdayAt("15:00")))
    }

    @Test
    fun `last finished today is the one to rate`() {
        assertEquals("2", TimetableLogic.lastFinishedToday(week, tuesdayAt("12:00"))?.id)
        assertNull(TimetableLogic.lastFinishedToday(week, tuesdayAt("09:00")))
    }

    @Test
    fun `overlapping slots clash but back to back ones do not`() {
        val a = Slot(MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0))
        val overlapping = Slot(MONDAY, LocalTime.of(9, 30), LocalTime.of(10, 30))
        val backToBack = Slot(MONDAY, LocalTime.of(10, 0), LocalTime.of(11, 0))
        val otherDay = Slot(TUESDAY, LocalTime.of(9, 0), LocalTime.of(10, 0))
        assertTrue(TimetableLogic.overlaps(a, overlapping))
        assertTrue(!TimetableLogic.overlaps(a, backToBack))
        assertTrue(!TimetableLogic.overlaps(a, otherDay))
        val clashes = TimetableLogic.clashes(listOf("a" to a, "b" to overlapping, "c" to backToBack))
        assertEquals(listOf("a" to "b", "b" to "c"), clashes)
    }

    @Test
    fun `time validation`() {
        val early = LocalTime.of(8, 0)
        val late = LocalTime.of(19, 0)
        assertNotNull(TimetableLogic.validateTimes(null, LocalTime.of(10, 0), early, late))
        assertNotNull(TimetableLogic.validateTimes(LocalTime.of(11, 0), LocalTime.of(10, 0), early, late))
        assertNotNull(TimetableLogic.validateTimes(LocalTime.of(7, 0), LocalTime.of(9, 0), early, late))
        assertNull(TimetableLogic.validateTimes(LocalTime.of(9, 0), LocalTime.of(10, 0), early, late))
    }
}
