package uk.ac.leeds.unileeds.data

import java.nio.file.Path
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

private fun Map<String, String>.s(key: String): String = this[key]?.trim() ?: ""
private fun splitSteps(text: String): List<String> = text.split("|").map { it.trim() }.filter { it.isNotEmpty() }

fun newId(): String = UUID.randomUUID().toString().take(8)

/**
 * All app data, kept in CSV files in one folder (the spec allows txt/csv in place of a database).
 */
class Store(dataDir: Path) {

    private val usersTable = CsvTable(dataDir.resolve("users.csv"), listOf("id", "name", "role"))
    private val enrolmentsTable = CsvTable(dataDir.resolve("enrolments.csv"), listOf("userId", "moduleCode"))
    private val sessionsTable = CsvTable(
        dataDir.resolve("sessions.csv"),
        listOf("id", "moduleCode", "moduleName", "type", "day", "start", "end", "roomCode", "lecturerId", "changed", "previous", "note"),
    )
    private val roomsTable = CsvTable(
        dataDir.resolve("rooms.csv"),
        listOf("code", "name", "building", "signName", "floor", "directions"),
    )
    private val eventsTable = CsvTable(
        dataDir.resolve("events.csv"),
        listOf("id", "userId", "title", "tag", "colour", "day", "start", "end"),
    )
    private val alertsTable = CsvTable(
        dataDir.resolve("alerts.csv"),
        listOf("id", "title", "service", "severity", "message", "guideId", "audience", "active", "postedAt"),
    )
    private val guidesTable = CsvTable(dataDir.resolve("guides.csv"), listOf("id", "title", "category", "summary", "steps"))
    private val announcementsTable = CsvTable(
        dataDir.resolve("announcements.csv"),
        listOf("id", "moduleCode", "title", "body", "author", "postedAt"),
    )
    private val readsTable = CsvTable(dataDir.resolve("announcement_reads.csv"), listOf("userId", "announcementId"))
    private val ratingsTable = CsvTable(dataDir.resolve("ratings.csv"), listOf("userId", "sessionId", "stars"))

    // ---------- Users and enrolments ----------

    fun users(): List<User> = usersTable.readAll().mapNotNull { row ->
        val role = runCatching { Role.valueOf(row.s("role").uppercase()) }.getOrNull() ?: return@mapNotNull null
        User(row.s("id"), row.s("name"), role)
    }

    fun user(id: String): User? = users().firstOrNull { it.id == id }

    fun modulesFor(userId: String): Set<String> =
        enrolmentsTable.readAll().filter { it.s("userId") == userId }.map { it.s("moduleCode") }.toSet()

    // ---------- Timetabled sessions ----------

    fun sessions(): List<TeachingSession> = sessionsTable.readAll().map { row ->
        TeachingSession(
            id = row.s("id"),
            moduleCode = row.s("moduleCode"),
            moduleName = row.s("moduleName"),
            type = row.s("type"),
            day = DayOfWeek.valueOf(row.s("day").uppercase()),
            start = LocalTime.parse(row.s("start")),
            end = LocalTime.parse(row.s("end")),
            roomCode = row.s("roomCode"),
            lecturerId = row.s("lecturerId"),
            changed = row.s("changed").equals("true", ignoreCase = true),
            previous = row.s("previous"),
            note = row.s("note"),
        )
    }

    fun session(id: String): TeachingSession? = sessions().firstOrNull { it.id == id }

    fun sessionsForStudent(userId: String): List<TeachingSession> {
        val modules = modulesFor(userId)
        return sessions().filter { it.moduleCode in modules }
    }

    fun sessionsForLecturer(userId: String): List<TeachingSession> = sessions().filter { it.lecturerId == userId }

    fun updateSession(updated: TeachingSession) {
        sessionsTable.update { rows ->
            rows.map { row -> if (row.s("id") == updated.id) sessionRow(updated) else row }
        }
    }

    private fun sessionRow(s: TeachingSession) = mapOf(
        "id" to s.id,
        "moduleCode" to s.moduleCode,
        "moduleName" to s.moduleName,
        "type" to s.type,
        "day" to s.day.name,
        "start" to s.start.format(HHMM),
        "end" to s.end.format(HHMM),
        "roomCode" to s.roomCode,
        "lecturerId" to s.lecturerId,
        "changed" to s.changed.toString(),
        "previous" to s.previous,
        "note" to s.note,
    )

    // ---------- Rooms ----------

    fun rooms(): List<Room> = roomsTable.readAll().map { row ->
        Room(
            code = row.s("code"),
            name = row.s("name"),
            building = row.s("building"),
            signName = row.s("signName"),
            floor = row.s("floor"),
            directions = splitSteps(row.s("directions")),
        )
    }

    fun room(code: String): Room? = rooms().firstOrNull { it.code.equals(code, ignoreCase = true) }

    fun searchRooms(query: String): List<Room> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return rooms().filter { room ->
            listOf(room.code, room.name, room.building, room.signName).any { it.contains(q, ignoreCase = true) }
        }
    }

    // ---------- Personal events ----------

    fun events(userId: String): List<PersonalEvent> = eventsTable.readAll()
        .filter { it.s("userId") == userId }
        .map { row ->
            PersonalEvent(
                id = row.s("id"),
                userId = row.s("userId"),
                title = row.s("title"),
                tag = row.s("tag"),
                colour = row.s("colour"),
                day = DayOfWeek.valueOf(row.s("day").uppercase()),
                start = LocalTime.parse(row.s("start")),
                end = LocalTime.parse(row.s("end")),
            )
        }

    fun addEvent(e: PersonalEvent) {
        eventsTable.append(
            mapOf(
                "id" to e.id,
                "userId" to e.userId,
                "title" to e.title,
                "tag" to e.tag,
                "colour" to e.colour,
                "day" to e.day.name,
                "start" to e.start.format(HHMM),
                "end" to e.end.format(HHMM),
            ),
        )
    }

    fun deleteEvent(userId: String, eventId: String) {
        eventsTable.update { rows -> rows.filterNot { it.s("id") == eventId && it.s("userId") == userId } }
    }

    // ---------- IT alerts ----------

    fun alerts(): List<Alert> = alertsTable.readAll().map { row ->
        Alert(
            id = row.s("id"),
            title = row.s("title"),
            service = row.s("service"),
            severity = row.s("severity"),
            message = row.s("message"),
            guideId = row.s("guideId"),
            audience = row.s("audience"),
            active = row.s("active").equals("true", ignoreCase = true),
            postedAt = LocalDateTime.parse(row.s("postedAt")),
        )
    }.sortedByDescending { it.postedAt }

    fun activeAlerts(): List<Alert> = alerts().filter { it.active }

    /** Alerts shown to this user: audience is "all", "students" or "staff". */
    fun activeAlertsFor(user: User): List<Alert> = activeAlerts().filter { alert ->
        when (alert.audience) {
            "students" -> user.role == Role.STUDENT
            "staff" -> user.role != Role.STUDENT
            else -> true
        }
    }

    fun addAlert(a: Alert) {
        alertsTable.append(alertRow(a))
    }

    fun endAlert(id: String) {
        alertsTable.update { rows ->
            rows.map { row -> if (row.s("id") == id) row + ("active" to "false") else row }
        }
    }

    private fun alertRow(a: Alert) = mapOf(
        "id" to a.id,
        "title" to a.title,
        "service" to a.service,
        "severity" to a.severity,
        "message" to a.message,
        "guideId" to a.guideId,
        "audience" to a.audience,
        "active" to a.active.toString(),
        "postedAt" to a.postedAt.withNano(0).toString(),
    )

    // ---------- Help guides ----------

    fun guides(): List<Guide> = guidesTable.readAll().map { row ->
        Guide(row.s("id"), row.s("title"), row.s("category"), row.s("summary"), splitSteps(row.s("steps")))
    }

    fun guide(id: String): Guide? = guides().firstOrNull { it.id == id }

    fun addGuide(g: Guide) {
        guidesTable.append(
            mapOf(
                "id" to g.id,
                "title" to g.title,
                "category" to g.category,
                "summary" to g.summary,
                "steps" to g.steps.joinToString("|") { it.replace("|", "/") },
            ),
        )
    }

    // ---------- Module announcements ----------

    fun announcements(): List<Announcement> = announcementsTable.readAll().map { row ->
        Announcement(
            id = row.s("id"),
            moduleCode = row.s("moduleCode"),
            title = row.s("title"),
            body = row.s("body"),
            author = row.s("author"),
            postedAt = LocalDateTime.parse(row.s("postedAt")),
        )
    }.sortedByDescending { it.postedAt }

    fun announcementsFor(userId: String): List<Announcement> {
        val modules = modulesFor(userId)
        return announcements().filter { it.moduleCode in modules }
    }

    fun readAnnouncementIds(userId: String): Set<String> =
        readsTable.readAll().filter { it.s("userId") == userId }.map { it.s("announcementId") }.toSet()

    fun unreadAnnouncementsFor(userId: String): List<Announcement> {
        val read = readAnnouncementIds(userId)
        return announcementsFor(userId).filter { it.id !in read }
    }

    fun markAllRead(userId: String) {
        val unread = unreadAnnouncementsFor(userId)
        if (unread.isEmpty()) return
        readsTable.update { rows -> rows + unread.map { mapOf("userId" to userId, "announcementId" to it.id) } }
    }

    fun addAnnouncement(a: Announcement) {
        announcementsTable.append(
            mapOf(
                "id" to a.id,
                "moduleCode" to a.moduleCode,
                "title" to a.title,
                "body" to a.body,
                "author" to a.author,
                "postedAt" to a.postedAt.withNano(0).toString(),
            ),
        )
    }

    // ---------- Lecture ratings ----------

    fun rating(userId: String, sessionId: String): Int? = ratingsTable.readAll()
        .firstOrNull { it.s("userId") == userId && it.s("sessionId") == sessionId }
        ?.s("stars")?.toIntOrNull()

    fun rate(userId: String, sessionId: String, stars: Int) {
        ratingsTable.update { rows ->
            rows.filterNot { it.s("userId") == userId && it.s("sessionId") == sessionId } +
                mapOf("userId" to userId, "sessionId" to sessionId, "stars" to stars.toString())
        }
    }

    fun averageRating(sessionId: String): Double? {
        val stars = ratingsTable.readAll().filter { it.s("sessionId") == sessionId }.mapNotNull { it.s("stars").toIntOrNull() }
        return if (stars.isEmpty()) null else stars.average()
    }
}
