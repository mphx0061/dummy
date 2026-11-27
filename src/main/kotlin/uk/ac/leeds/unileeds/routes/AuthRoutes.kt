package uk.ac.leeds.unileeds.routes

import io.ktor.server.pebble.PebbleContent
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.sessions.clear
import io.ktor.server.sessions.sessions
import io.ktor.server.sessions.set
import uk.ac.leeds.unileeds.UserSession
import uk.ac.leeds.unileeds.data.Role
import uk.ac.leeds.unileeds.data.Store
import uk.ac.leeds.unileeds.homeFor
import uk.ac.leeds.unileeds.model

/**
 * Demo sign-in: pick a user from users.csv. The spec says a real login system is not expected.
 */
fun Route.authRoutes(store: Store) {
    get("/login") {
        val users = store.users()
        call.respond(
            PebbleContent(
                "login.peb",
                model(
                    "students" to users.filter { it.role == Role.STUDENT },
                    "lecturers" to users.filter { it.role == Role.LECTURER },
                    "itStaff" to users.filter { it.role == Role.IT },
                ),
            ),
        )
    }

    post("/login") {
        val userId = call.receiveParameters()["userId"].orEmpty()
        val user = store.user(userId)
        if (user == null) {
            call.respondRedirect("/login")
            return@post
        }
        call.sessions.set(UserSession(user.id))
        call.respondRedirect(homeFor(user))
    }

    get("/logout") {
        call.sessions.clear<UserSession>()
        call.respondRedirect("/login")
    }
}
