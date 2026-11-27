package uk.ac.leeds.unileeds.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.pebble.PebbleContent
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import uk.ac.leeds.unileeds.data.Announcement
import uk.ac.leeds.unileeds.data.Role
import uk.ac.leeds.unileeds.data.Store
import uk.ac.leeds.unileeds.data.TeachingSession
import uk.ac.leeds.unileeds.data.newId
import uk.ac.leeds.unileeds.logic.TimetableLogic
import uk.ac.leeds.unileeds.model
import uk.ac.leeds.unileeds.requireUser
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

data class TeachingRow(val session: TeachingSession, val roomName: String, val averageRating: String)
data class ModuleOption(val code: String, val name: String)

/** Lecturer pages: change a class's time or room, post module announcements. */
fun Route.staffRoutes(store: Store, clock: Clock) {

    get("/staff") {
        val user = call.requireUser(store, Role.LECTURER) ?: return@get
        val rooms = store.rooms().associateBy { it.code }
        val rows = store.sessionsForLecturer(user.id)
            .sortedWith(compareBy({ it.day }, { it.start }))
            .map { s ->
                TeachingRow(
                    session = s,
                    roomName = rooms[s.roomCode]?.let { "${it.name}, ${it.signName}" } ?: s.roomCode,
                    averageRating = store.averageRating(s.id)?.let { "%.1f / 5".format(it) } ?: "No ratings yet",
                )
            }
        call.respond(
            PebbleContent(
                "staff_teaching.peb",
                model(
                    "user" to user,
                    "active" to "staff",
                    "rows" to rows,
                    "saved" to (call.request.queryParameters["saved"] == "1"),
                    "posted" to (call.request.queryParameters["posted"] == "1"),
                ),
            ),
        )
    }

    get("/staff/sessions/{id}") {
        val user = call.requireUser(store, Role.LECTURER) ?: return@get
        val session = store.session(call.parameters["id"].orEmpty())
        if (session == null || session.lecturerId != user.id) {
            call.respond(HttpStatusCode.NotFound, PebbleContent("error.peb", model("user" to user, "message" to "Session not found.")))
            return@get
        }
        val form = mapOf(
            "day" to session.day.name,
            "start" to session.startText,
            "end" to session.endText,
            "room" to session.roomCode,
            "note" to "",
        )
        call.respond(editPage(store, user.id, session, form, emptyList()))
    }

    post("/staff/sessions/{id}") {
        val user = call.requireUser(store, Role.LECTURER) ?: return@post
        val session = store.session(call.parameters["id"].orEmpty())
        if (session == null || session.lecturerId != user.id) {
            call.respond(HttpStatusCode.NotFound, PebbleContent("error.peb", model("user" to user, "message" to "Session not found.")))
            return@post
        }
        val params = call.receiveParameters()
        val form = listOf("day", "start", "end", "room", "note").associateWith { params[it].orEmpty().trim() }
        val errors = mutableListOf<String>()

        val day = runCatching { DayOfWeek.valueOf(form.getValue("day")) }.getOrNull()
        if (day == null || day !in WEEKDAYS) errors += "Choose a day from Monday to Friday."
        val start = runCatching { LocalTime.parse(form.getValue("start")) }.getOrNull()
        val end = runCatching { LocalTime.parse(form.getValue("end")) }.getOrNull()
        TimetableLogic.validateTimes(start, end, GRID_START, GRID_END)?.let { errors += it }
        val room = store.room(form.getValue("room"))
        if (room == null) errors += "Choose a room from the list."
        if (form.getValue("note").length > 200) errors += "Keep the note under 200 characters."

        if (errors.isEmpty() && day != null && start != null && end != null && room != null) {
            val newSlot = uk.ac.leeds.unileeds.data.Slot(day, start, end)
            val roomClash = store.sessions().firstOrNull {
                it.id != session.id && it.roomCode == room.code && TimetableLogic.overlaps(it.slot, newSlot)
            }
            if (roomClash != null) {
                errors += "${room.name} is already booked for ${roomClash.moduleCode} at that time."
            }
        }

        if (errors.isNotEmpty() || day == null || start == null || end == null || room == null) {
            call.respond(HttpStatusCode.BadRequest, editPage(store, user.id, session, form, errors))
            return@post
        }

        val nothingChanged = day == session.day && start == session.start && end == session.end && room.code == session.roomCode
        if (nothingChanged) {
            call.respondRedirect("/staff")
            return@post
        }
        // Keep the original details if the class has already been changed once.
        val previous = if (session.changed && session.previous.isNotBlank()) {
            session.previous
        } else {
            "${session.dayShort} ${session.timeText}, ${session.roomCode}"
        }
        store.updateSession(
            session.copy(
                day = day,
                start = start,
                end = end,
                roomCode = room.code,
                changed = true,
                previous = previous,
                note = form.getValue("note"),
            ),
        )
        call.respondRedirect("/staff?saved=1")
    }

    get("/staff/announcements/new") {
        val user = call.requireUser(store, Role.LECTURER) ?: return@get
        call.respond(announcePage(store, user.id, emptyMap(), emptyList()))
    }

    post("/staff/announcements") {
        val user = call.requireUser(store, Role.LECTURER) ?: return@post
        val params = call.receiveParameters()
        val form = listOf("module", "title", "body").associateWith { params[it].orEmpty().trim() }
        val myModules = store.sessionsForLecturer(user.id).map { it.moduleCode }.toSet()
        val errors = mutableListOf<String>()
        if (form.getValue("module") !in myModules) errors += "Choose one of your modules."
        if (form.getValue("title").isEmpty()) errors += "Add a title."
        if (form.getValue("title").length > 100) errors += "Keep the title under 100 characters."
        if (form.getValue("body").isEmpty()) errors += "Write the announcement."
        if (form.getValue("body").length > 2000) errors += "Keep the announcement under 2000 characters."
        if (errors.isNotEmpty()) {
            call.respond(HttpStatusCode.BadRequest, announcePage(store, user.id, form, errors))
            return@post
        }
        store.addAnnouncement(
            Announcement(
                id = newId(),
                moduleCode = form.getValue("module"),
                title = form.getValue("title"),
                body = form.getValue("body"),
                author = user.name,
                postedAt = LocalDateTime.now(clock),
            ),
        )
        call.respondRedirect("/staff?posted=1")
    }
}

private fun editPage(store: Store, userId: String, session: TeachingSession, form: Map<String, String>, errors: List<String>) =
    PebbleContent(
        "staff_edit.peb",
        model(
            "user" to store.user(userId),
            "active" to "staff",
            "session" to session,
            "currentRoom" to store.room(session.roomCode),
            "rooms" to store.rooms(),
            "days" to DAY_OPTIONS,
            "form" to form,
            "errors" to errors,
        ),
    )

private fun announcePage(store: Store, userId: String, form: Map<String, String>, errors: List<String>) =
    PebbleContent(
        "staff_announce.peb",
        model(
            "user" to store.user(userId),
            "active" to "announce",
            "modules" to store.sessionsForLecturer(userId)
                .map { ModuleOption(it.moduleCode, it.moduleName) }
                .distinct(),
            "form" to form,
            "errors" to errors,
        ),
    )
