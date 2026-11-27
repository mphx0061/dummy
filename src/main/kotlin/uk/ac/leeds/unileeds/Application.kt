package uk.ac.leeds.unileeds

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.staticResources
import io.ktor.server.netty.Netty
import io.ktor.server.pebble.Pebble
import io.ktor.server.pebble.PebbleContent
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.routing
import io.ktor.server.sessions.SessionSerializer
import io.ktor.server.sessions.Sessions
import io.ktor.server.sessions.cookie
import io.ktor.server.sessions.get
import io.ktor.server.sessions.sessions
import io.pebbletemplates.pebble.loader.ClasspathLoader
import uk.ac.leeds.unileeds.data.Role
import uk.ac.leeds.unileeds.data.Store
import uk.ac.leeds.unileeds.data.User
import uk.ac.leeds.unileeds.routes.authRoutes
import uk.ac.leeds.unileeds.routes.itRoutes
import uk.ac.leeds.unileeds.routes.staffRoutes
import uk.ac.leeds.unileeds.routes.studentRoutes
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(Netty, port = port) { module() }.start(wait = true)
}

/**
 * The clock the app uses for "now". Set DEMO_NOW (e.g. 2026-11-24T10:30) to pretend it is a
 * particular time, so the Now tab can be demonstrated outside teaching hours.
 */
fun defaultClock(): Clock {
    val zone = ZoneId.of("Europe/London")
    val demo = System.getenv("DEMO_NOW")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
    return if (demo != null) Clock.fixed(demo.atZone(zone).toInstant(), zone) else Clock.system(zone)
}

fun Application.module(
    dataDir: Path = Paths.get(System.getenv("DATA_DIR") ?: "data"),
    clock: Clock = defaultClock(),
) {
    val store = Store(dataDir)

    install(Pebble) {
        loader(ClasspathLoader().apply { prefix = "templates" })
    }

    install(Sessions) {
        cookie<UserSession>("unileeds_user") {
            cookie.path = "/"
            cookie.httpOnly = true
            serializer = object : SessionSerializer<UserSession> {
                override fun serialize(session: UserSession): String = session.userId
                override fun deserialize(text: String): UserSession = UserSession(text)
            }
        }
    }

    install(StatusPages) {
        status(HttpStatusCode.NotFound) { call, _ ->
            call.respond(HttpStatusCode.NotFound, PebbleContent("error.peb", model("message" to "Page not found.")))
        }
        exception<Throwable> { call, cause ->
            call.application.environment.log.error("Unhandled error", cause)
            call.respond(
                HttpStatusCode.InternalServerError,
                PebbleContent("error.peb", model("message" to "Something went wrong. Please try again.")),
            )
        }
    }

    routing {
        staticResources("/static", "static")
        authRoutes(store)
        studentRoutes(store, clock)
        staffRoutes(store, clock)
        itRoutes(store, clock)
    }
}

/** Who is signed in. The cookie only holds the user id (no real login, as the spec allows). */
data class UserSession(val userId: String)

/** Builds a Pebble model, dropping null values (Pebble models cannot hold nulls). */
fun model(vararg pairs: Pair<String, Any?>): Map<String, Any> =
    pairs.mapNotNull { (key, value) -> value?.let { key to it } }.toMap()

/**
 * Returns the signed-in user, or redirects to the sign-in page (or shows "no access") and returns null.
 * Use as: `val user = call.requireUser(store, Role.IT) ?: return@get`
 */
suspend fun ApplicationCall.requireUser(store: Store, vararg roles: Role): User? {
    val user = sessions.get<UserSession>()?.let { store.user(it.userId) }
    if (user == null) {
        respondRedirect("/login")
        return null
    }
    if (roles.isNotEmpty() && user.role !in roles) {
        respond(
            HttpStatusCode.Forbidden,
            PebbleContent("error.peb", model("user" to user, "message" to "You don't have access to this page.")),
        )
        return null
    }
    return user
}

/** Where each kind of user lands after signing in. */
fun homeFor(user: User): String = when (user.role) {
    Role.STUDENT -> "/"
    Role.LECTURER -> "/staff"
    Role.IT -> "/it"
}
