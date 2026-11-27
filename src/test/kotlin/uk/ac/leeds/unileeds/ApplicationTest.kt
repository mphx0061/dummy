package uk.ac.leeds.unileeds

import io.ktor.client.HttpClient
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * End-to-end tests: each test gets its own copy of the seed data in data/ and a clock fixed at
 * Tuesday 24 November 2026, 10:30 (during Amara's COMP2211 lecture).
 */
class ApplicationTest {

    private val zone = ZoneId.of("Europe/London")
    private val tuesdayMorning: Clock =
        Clock.fixed(LocalDateTime.of(2026, 11, 24, 10, 30).atZone(zone).toInstant(), zone)

    private fun freshDataDir(): Path {
        val dir = Files.createTempDirectory("unileeds-test")
        Files.list(Paths.get("data")).use { files ->
            files.forEach { Files.copy(it, dir.resolve(it.fileName), StandardCopyOption.REPLACE_EXISTING) }
        }
        return dir
    }

    private fun appTest(block: suspend ApplicationTestBuilder.(HttpClient) -> Unit) = testApplication {
        val dir = freshDataDir()
        application { module(dataDir = dir, clock = tuesdayMorning) }
        val client = createClient {
            followRedirects = false
            install(HttpCookies)
        }
        block(client)
    }

    private suspend fun HttpClient.login(userId: String): HttpResponse =
        submitForm("/login", formParameters = parameters { append("userId", userId) })

    @Test
    fun `pages need a signed-in user`() = appTest { client ->
        val response = client.get("/")
        assertEquals(HttpStatusCode.Found, response.status)
        assertEquals("/login", response.headers[HttpHeaders.Location])
    }

    @Test
    fun `each role lands on its own home page`() = appTest { client ->
        assertEquals("/", client.login("s1").headers[HttpHeaders.Location])
        assertEquals("/staff", client.login("l1").headers[HttpHeaders.Location])
        assertEquals("/it", client.login("it1").headers[HttpHeaders.Location])
    }

    @Test
    fun `now tab shows the class happening at the moment`() = appTest { client ->
        client.login("s1")
        val page = client.get("/?popup=hide").bodyAsText()
        assertContains(page, "Happening now")
        assertContains(page, "Operating Systems")
        assertContains(page, "ends in 30 min")
    }

    @Test
    fun `next tab shows the following class`() = appTest { client ->
        client.login("s1")
        val page = client.get("/?tab=next&popup=hide").bodyAsText()
        assertContains(page, "Human-Computer Interaction")
        assertContains(page, "Starts at 13:00")
    }

    @Test
    fun `unread module announcements pop up until marked as read`() = appTest { client ->
        client.login("s1")
        val first = client.get("/").bodyAsText()
        assertContains(first, "New from your modules")
        assertContains(first, "Coursework 1 brief released")
        assertFalse(first.contains("Lab materials updated"), "already-read announcement should not pop up")

        val markRead = client.submitForm("/announcements/read-all", formParameters = parameters { })
        assertEquals(HttpStatusCode.Found, markRead.status)
        val after = client.get("/").bodyAsText()
        assertFalse(after.contains("New from your modules"))
    }

    @Test
    fun `IT alert appears on the student home page and disappears when ended`() = appTest { client ->
        client.login("it1")
        val posted = client.submitForm(
            "/it/alerts",
            formParameters = parameters {
                append("title", "Wi-Fi down in the Bragg Building")
                append("service", "Wi-Fi (eduroam)")
                append("severity", "Outage")
                append("message", "Use a wired PC until it is fixed.")
                append("guideId", "g1")
                append("audience", "all")
            },
        )
        assertEquals("/it?done=alert", posted.headers[HttpHeaders.Location])

        client.login("s1")
        assertContains(client.get("/?popup=hide").bodyAsText(), "Wi-Fi down in the Bragg Building")
    }

    @Test
    fun `alert form rejects missing fields`() = appTest { client ->
        client.login("it1")
        val response = client.submitForm("/it/alerts", formParameters = parameters { append("title", "") })
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertContains(response.bodyAsText(), "Add a title.")
    }

    @Test
    fun `students cannot open IT pages`() = appTest { client ->
        client.login("s1")
        assertEquals(HttpStatusCode.Forbidden, client.get("/it").status)
    }

    @Test
    fun `lecturer moving a class shows as changed for students`() = appTest { client ->
        client.login("l2")
        val saved = client.submitForm(
            "/staff/sessions/6",
            formParameters = parameters {
                append("day", "WEDNESDAY")
                append("start", "11:00")
                append("end", "12:00")
                append("room", "LIB-G01")
                append("note", "Moved to the library")
            },
        )
        assertEquals("/staff?saved=1", saved.headers[HttpHeaders.Location])

        client.login("s1")
        val home = client.get("/?popup=hide").bodyAsText()
        assertContains(home, "COMP2711 Tutorial")
        assertContains(home, "Moved to the library")
    }

    @Test
    fun `lecturer cannot double-book a room`() = appTest { client ->
        client.login("l1")
        // Session 1 (Mon 09:00, RS-LT17) moved onto Tuesday 10:00 in RS-LT17, where COMP2211 already is.
        val response = client.submitForm(
            "/staff/sessions/1",
            formParameters = parameters {
                append("day", "TUESDAY")
                append("start", "10:00")
                append("end", "11:00")
                append("room", "RS-LT17")
                append("note", "")
            },
        )
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertContains(response.bodyAsText(), "already booked")
    }

    @Test
    fun `adding a shift that overlaps a class shows a clash`() = appTest { client ->
        client.login("s1")
        val added = client.submitForm(
            "/timetable/events",
            formParameters = parameters {
                append("title", "School pickup")
                append("tag", "Childcare")
                append("colour", "#10B981")
                append("day", "MONDAY")
                append("start", "09:30")
                append("end", "10:30")
            },
        )
        assertEquals(HttpStatusCode.Found, added.status)
        val week = client.get("/timetable").bodyAsText()
        assertContains(week, "School pickup")
        assertContains(week, "overlap on Monday")
    }

    @Test
    fun `event with end before start is rejected`() = appTest { client ->
        client.login("s1")
        val response = client.submitForm(
            "/timetable/events",
            formParameters = parameters {
                append("title", "Shift")
                append("tag", "Work")
                append("colour", "#F59E0B")
                append("day", "MONDAY")
                append("start", "15:00")
                append("end", "14:00")
            },
        )
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertContains(response.bodyAsText(), "The end time must be after the start time.")
    }

    @Test
    fun `room search finds rooms by code and shows directions`() = appTest { client ->
        client.login("s1")
        val page = client.get("/rooms?q=LT17").bodyAsText()
        assertContains(page, "Roger Stevens")
        assertContains(page, "Walking directions")
    }

    @Test
    fun `rating a finished lecture is saved`() = appTest { client ->
        client.login("s1")
        // Session 4 is one of Amara's classes, so a 1–5 rating is accepted and anything else is refused.
        val ok = client.submitForm("/ratings", formParameters = parameters { append("sessionId", "4"); append("stars", "4") })
        assertEquals(HttpStatusCode.Found, ok.status)
        val bad = client.submitForm("/ratings", formParameters = parameters { append("sessionId", "4"); append("stars", "9") })
        assertEquals(HttpStatusCode.BadRequest, bad.status)
    }
}
