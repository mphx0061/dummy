package uk.ac.leeds.unileeds.routes

import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.server.application.ApplicationCall
import io.ktor.server.pebble.PebbleContent
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import uk.ac.leeds.unileeds.data.PersonalEvent
import uk.ac.leeds.unileeds.data.Role
import uk.ac.leeds.unileeds.data.Room
import uk.ac.leeds.unileeds.data.Store
import uk.ac.leeds.unileeds.data.TeachingSession
import uk.ac.leeds.unileeds.data.User
import uk.ac.leeds.unileeds.data.fullName
import uk.ac.leeds.unileeds.data.newId
import uk.ac.leeds.unileeds.homeFor
import uk.ac.leeds.unileeds.logic.TimetableLogic
import uk.ac.leeds.unileeds.model
import uk.ac.leeds.unileeds.requireUser
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

// ----- View models for the templates -----

data class NowCard(val session: TeachingSession, val room: Room?, val minutesLeft: Long, val progress: Int)
data class NextCard(val session: TeachingSession, val room: Room?, val startsText: String)
data class TodayRow(val session: TeachingSession, val room: Room?, val current: Boolean, val finished: Boolean)
data class RateCard(val session: TeachingSession, val stars: Int)

data class WeekItem(
    val id: String,
    val lecture: Boolean,
    val title: String,
    val subtitle: String,
    val timeText: String,
    val top: Int,
    val height: Int,
    val colour: String,
    val changed: Boolean,
    val clash: Boolean,
)

data class DayColumn(val name: String, val items: List<WeekItem>)
data class Option(val value: String, val label: String)

val WEEKDAYS = listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
val DAY_OPTIONS = WEEKDAYS.map { Option(it.name, it.fullName()) }
val TAGS = listOf("Work", "Childcare", "Study", "Social", "Other")
val COLOURS = listOf(
    Option("#F59E0B", "Amber"),
    Option("#10B981", "Green"),
    Option("#8B5CF6", "Purple"),
    Option("#EC4899", "Pink"),
    Option("#0EA5E9", "Sky blue"),
    Option("#64748B", "Grey"),
)
const val LECTURE_COLOUR = "#1E3A5F"
val GRID_START: LocalTime = LocalTime.of(8, 0)
val GRID_END: LocalTime = LocalTime.of(19, 0)
const val PX_PER_HOUR = 56

private fun gridHours(): List<String> =
    (GRID_START.hour until GRID_END.hour).map { "%02d:00".format(it) }

private fun parseTime(text: String?): LocalTime? = text?.let { runCatching { LocalTime.parse(it.trim()) }.getOrNull() }

fun Route.studentRoutes(store: Store, clock: Clock) {

    // ---------- Home: Now/Next tab, today, changes, announcements pop-up ----------
    get("/") {
        val user = call.requireUser(store) ?: return@get
        if (user.role != Role.STUDENT) {
            call.respondRedirect(homeFor(user))
            return@get
        }
        val now = LocalDateTime.now(clock)
        val sessions = store.sessionsForStudent(user.id)
        val rooms = store.rooms().associateBy { it.code }
        val params = call.request.queryParameters

        val current = TimetableLogic.current(sessions, now)?.let {
            NowCard(it, rooms[it.roomCode], TimetableLogic.minutesLeft(it, now), TimetableLogic.progressPercent(it, now))
        }
        val next = TimetableLogic.next(sessions, now)?.let {
            NextCard(it, rooms[it.roomCode], TimetableLogic.startsText(it, now))
        }
        val today = sessions.filter { it.day == now.dayOfWeek }.sortedBy { it.start }.map {
            TodayRow(
                session = it,
                room = rooms[it.roomCode],
                current = it.id == current?.session?.id,
                finished = !it.end.isAfter(now.toLocalTime()),
            )
        }
        val toRate = TimetableLogic.lastFinishedToday(sessions, now)?.let {
            RateCard(it, store.rating(user.id, it.id) ?: 0)
        }
        val unread = store.unreadAnnouncementsFor(user.id)

        call.respond(
            PebbleContent(
                "home.peb",
                model(
                    "user" to user,
                    "active" to "home",
                    "alerts" to store.activeAlertsFor(user),
                    "tab" to (if (params["tab"] == "next") "next" else "now"),
                    "current" to current,
                    "next" to next,
                    "today" to today,
                    "todayName" to now.dayOfWeek.fullName(),
                    "changes" to sessions.filter { it.changed },
                    "rate" to toRate,
                    "starOptions" to listOf(1, 2, 3, 4, 5),
                    "rated" to (params["rated"] == "1"),
                    "unread" to unread,
                    "showPopup" to (unread.isNotEmpty() && params["popup"] != "hide"),
                ),
            ),
        )
    }

    // ---------- Lecture ratings ----------
    post("/ratings") {
        val user = call.requireUser(store, Role.STUDENT) ?: return@post
        val form = call.receiveParameters()
        val sessionId = form["sessionId"].orEmpty()
        val stars = form["stars"]?.toIntOrNull()
        val allowed = store.sessionsForStudent(user.id).any { it.id == sessionId }
        if (!allowed || stars == null || stars !in 1..5) {
            call.respond(HttpStatusCode.BadRequest, PebbleContent("error.peb", model("user" to user, "message" to "That rating could not be saved.")))
            return@post
        }
        store.rate(user.id, sessionId, stars)
        call.respondRedirect("/?popup=hide&rated=1")
    }

    // ---------- Module announcements ----------
    get("/announcements") {
        val user = call.requireUser(store, Role.STUDENT) ?: return@get
        val read = store.readAnnouncementIds(user.id)
        val items = store.announcementsFor(user.id).map { it to (it.id !in read) }
        call.respond(
            PebbleContent(
                "announcements.peb",
                model(
                    "user" to user,
                    "active" to "announcements",
                    "items" to items.map { mapOf("a" to it.first, "unread" to it.second) },
                ),
            ),
        )
    }

    post("/announcements/read-all") {
        val user = call.requireUser(store, Role.STUDENT) ?: return@post
        store.markAllRead(user.id)
        val back = call.receiveParameters()["back"]
        call.respondRedirect(if (back == "announcements") "/announcements" else "/")
    }

    // ---------- Week timetable with personal events and clashes ----------
    get("/timetable") {
        val user = call.requireUser(store, Role.STUDENT) ?: return@get
        call.respondTimetable(store, user, clock, emptyList(), emptyMap())
    }

    post("/timetable/events") {
        val user = call.requireUser(store, Role.STUDENT) ?: return@post
        val form = call.receiveParameters()
        val (event, errors) = parseEvent(form, user)
        if (event == null) {
            call.respondTimetable(store, user, clock, errors, formValues(form), HttpStatusCode.BadRequest)
            return@post
        }
        store.addEvent(event)
        call.respondRedirect("/timetable")
    }

    post("/timetable/events/{id}/delete") {
        val user = call.requireUser(store, Role.STUDENT) ?: return@post
        store.deleteEvent(user.id, call.parameters["id"].orEmpty())
        call.respondRedirect("/timetable")
    }

    // ---------- Room search and walking directions ----------
    get("/rooms") {
        val user = call.requireUser(store) ?: return@get
        val query = call.request.queryParameters["q"].orEmpty()
        val results = store.searchRooms(query)
        val selectedCode = call.request.queryParameters["room"]
        val selected = selectedCode?.let { store.room(it) } ?: results.singleOrNull()
        call.respond(
            PebbleContent(
                "rooms.peb",
                model(
                    "user" to user,
                    "active" to "rooms",
                    "q" to query,
                    "results" to results,
                    "searched" to query.isNotBlank(),
                    "selected" to selected,
                ),
            ),
        )
    }

    // ---------- Help guides (written by IT Services) ----------
    get("/guides") {
        val user = call.requireUser(store) ?: return@get
        call.respond(PebbleContent("guides.peb", model("user" to user, "active" to "guides", "guides" to store.guides())))
    }

    get("/guides/{id}") {
        val user = call.requireUser(store) ?: return@get
        val guide = store.guide(call.parameters["id"].orEmpty())
        if (guide == null) {
            call.respond(HttpStatusCode.NotFound, PebbleContent("error.peb", model("user" to user, "message" to "Guide not found.")))
            return@get
        }
        call.respond(PebbleContent("guide.peb", model("user" to user, "active" to "guides", "guide" to guide)))
    }
}

private fun formValues(form: Parameters): Map<String, String> =
    listOf("title", "tag", "colour", "day", "start", "end").associateWith { form[it].orEmpty() }

/** Validates the "add shift or personal event" form. */
fun parseEvent(form: Parameters, user: User): Pair<PersonalEvent?, List<String>> {
    val errors = mutableListOf<String>()
    val title = form["title"].orEmpty().trim()
    if (title.isEmpty()) errors += "Give the event a name."
    if (title.length > 60) errors += "Keep the name under 60 characters."
    val tag = form["tag"].orEmpty()
    if (tag !in TAGS) errors += "Choose a tag."
    val colour = form["colour"].orEmpty()
    if (COLOURS.none { it.value == colour }) errors += "Choose a colour."
    val day = runCatching { DayOfWeek.valueOf(form["day"].orEmpty()) }.getOrNull()
    if (day == null || day !in WEEKDAYS) errors += "Choose a day from Monday to Friday."
    val start = parseTime(form["start"])
    val end = parseTime(form["end"])
    TimetableLogic.validateTimes(start, end, GRID_START, GRID_END)?.let { errors += it }
    if (errors.isNotEmpty() || day == null || start == null || end == null) return null to errors
    return PersonalEvent(newId(), user.id, title, tag, colour, day, start, end) to emptyList()
}

private suspend fun ApplicationCall.respondTimetable(
    store: Store,
    user: User,
    clock: Clock,
    errors: List<String>,
    form: Map<String, String>,
    status: HttpStatusCode = HttpStatusCode.OK,
) {
    val now = LocalDateTime.now(clock)
    val sessions = store.sessionsForStudent(user.id)
    val events = store.events(user.id)
    val rooms = store.rooms().associateBy { it.code }

    val slots = sessions.map { "s${it.id}" to it.slot } + events.map { "e${it.id}" to it.slot }
    val clashPairs = TimetableLogic.clashes(slots)
    val clashIds = clashPairs.flatMap { listOf(it.first, it.second) }.toSet()
    val names = sessions.associate { "s${it.id}" to "${it.moduleCode} ${it.type.lowercase()}" } +
        events.associate { "e${it.id}" to it.title }
    val slotById = slots.toMap()
    val clashMessages = clashPairs.map { (a, b) ->
        val slot = slotById.getValue(a)
        "${names[a]} and ${names[b]} overlap on ${slot.day.fullName()}."
    }

    fun top(t: LocalTime) = (Duration.between(GRID_START, t).toMinutes() * PX_PER_HOUR / 60).toInt().coerceAtLeast(0)
    fun height(s: LocalTime, e: LocalTime) = (Duration.between(s, e).toMinutes() * PX_PER_HOUR / 60).toInt().coerceAtLeast(18)

    val columns = WEEKDAYS.map { day ->
        val lectureItems = sessions.filter { it.day == day }.map {
            WeekItem(
                id = it.id,
                lecture = true,
                title = "${it.moduleCode} ${it.type}",
                subtitle = rooms[it.roomCode]?.let { r -> "${r.name}, ${r.signName}" } ?: it.roomCode,
                timeText = it.timeText,
                top = top(it.start),
                height = height(it.start, it.end),
                colour = LECTURE_COLOUR,
                changed = it.changed,
                clash = "s${it.id}" in clashIds,
            )
        }
        val eventItems = events.filter { it.day == day }.map {
            WeekItem(
                id = it.id,
                lecture = false,
                title = it.title,
                subtitle = it.tag,
                timeText = it.timeText,
                top = top(it.start),
                height = height(it.start, it.end),
                colour = it.colour,
                changed = false,
                clash = "e${it.id}" in clashIds,
            )
        }
        DayColumn(
            name = if (day == now.dayOfWeek) "${day.fullName()} (today)" else day.fullName(),
            items = (lectureItems + eventItems).sortedBy { it.top },
        )
    }

    respond(
        status,
        PebbleContent(
            "timetable.peb",
            model(
                "user" to user,
                "active" to "timetable",
                "columns" to columns,
                "hours" to gridHours(),
                "gridHeight" to (Duration.between(GRID_START, GRID_END).toHours() * PX_PER_HOUR).toInt(),
                "hourHeight" to PX_PER_HOUR,
                "clashes" to clashMessages,
                "changed" to sessions.filter { it.changed },
                "events" to events.sortedWith(compareBy({ it.day }, { it.start })),
                "tags" to TAGS,
                "colours" to COLOURS,
                "days" to DAY_OPTIONS,
                "errors" to errors,
                "form" to form,
            ),
        ),
    )
}
