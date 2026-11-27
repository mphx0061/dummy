package uk.ac.leeds.unileeds.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.pebble.PebbleContent
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import uk.ac.leeds.unileeds.data.Alert
import uk.ac.leeds.unileeds.data.Guide
import uk.ac.leeds.unileeds.data.Role
import uk.ac.leeds.unileeds.data.Store
import uk.ac.leeds.unileeds.data.newId
import uk.ac.leeds.unileeds.model
import uk.ac.leeds.unileeds.requireUser
import java.time.Clock
import java.time.LocalDateTime

val SERVICES = listOf("Wi-Fi (eduroam)", "MFA / sign-in", "Printing", "Minerva", "Email", "Lab PCs", "Other")
val SEVERITIES = listOf("Information", "Disruption", "Outage")
val AUDIENCES = listOf(Option("all", "Everyone"), Option("students", "Students only"), Option("staff", "Staff only"))
val GUIDE_CATEGORIES = listOf("Wi-Fi", "Sign-in", "Printing", "Minerva", "Email", "Software", "Other")

/** IT Services pages: post and end outage alerts, write help guides. */
fun Route.itRoutes(store: Store, clock: Clock) {

    get("/it") {
        val user = call.requireUser(store, Role.IT) ?: return@get
        val alerts = store.alerts()
        call.respond(
            PebbleContent(
                "it_dashboard.peb",
                model(
                    "user" to user,
                    "active" to "it",
                    "activeAlerts" to alerts.filter { it.active },
                    "pastAlerts" to alerts.filter { !it.active }.take(10),
                    "guides" to store.guides(),
                    "flash" to flashMessage(call.request.queryParameters["done"]),
                ),
            ),
        )
    }

    get("/it/alerts/new") {
        val user = call.requireUser(store, Role.IT) ?: return@get
        call.respond(alertPage(store, user.id, mapOf("severity" to "Outage", "audience" to "all"), emptyList()))
    }

    post("/it/alerts") {
        val user = call.requireUser(store, Role.IT) ?: return@post
        val params = call.receiveParameters()
        val form = listOf("title", "service", "severity", "message", "guideId", "audience")
            .associateWith { params[it].orEmpty().trim() }
        val errors = mutableListOf<String>()
        if (form.getValue("title").isEmpty()) errors += "Add a title."
        if (form.getValue("title").length > 100) errors += "Keep the title under 100 characters."
        if (form.getValue("service") !in SERVICES) errors += "Choose the affected service."
        if (form.getValue("severity") !in SEVERITIES) errors += "Choose a severity."
        if (form.getValue("message").isEmpty()) errors += "Tell users what is affected and what to do."
        if (form.getValue("message").length > 500) errors += "Keep the message under 500 characters."
        if (AUDIENCES.none { it.value == form.getValue("audience") }) errors += "Choose who sees the alert."
        val guideId = form.getValue("guideId")
        if (guideId.isNotEmpty() && store.guide(guideId) == null) errors += "That help guide does not exist."
        if (errors.isNotEmpty()) {
            call.respond(HttpStatusCode.BadRequest, alertPage(store, user.id, form, errors))
            return@post
        }
        store.addAlert(
            Alert(
                id = newId(),
                title = form.getValue("title"),
                service = form.getValue("service"),
                severity = form.getValue("severity"),
                message = form.getValue("message"),
                guideId = guideId,
                audience = form.getValue("audience"),
                active = true,
                postedAt = LocalDateTime.now(clock),
            ),
        )
        call.respondRedirect("/it?done=alert")
    }

    post("/it/alerts/{id}/end") {
        call.requireUser(store, Role.IT) ?: return@post
        store.endAlert(call.parameters["id"].orEmpty())
        call.respondRedirect("/it?done=ended")
    }

    get("/it/guides/new") {
        val user = call.requireUser(store, Role.IT) ?: return@get
        call.respond(guidePage(store, user.id, emptyMap(), emptyList()))
    }

    post("/it/guides") {
        val user = call.requireUser(store, Role.IT) ?: return@post
        val params = call.receiveParameters()
        val form = listOf("title", "category", "summary", "steps").associateWith { params[it].orEmpty().trim() }
        val steps = form.getValue("steps").lines().map { it.trim() }.filter { it.isNotEmpty() }
        val errors = mutableListOf<String>()
        if (form.getValue("title").isEmpty()) errors += "Add a title."
        if (form.getValue("category") !in GUIDE_CATEGORIES) errors += "Choose a category."
        if (form.getValue("summary").length > 200) errors += "Keep the summary under 200 characters."
        if (steps.isEmpty()) errors += "Add at least one step (one per line)."
        if (steps.size > 20) errors += "Keep the guide to 20 steps or fewer."
        if (errors.isNotEmpty()) {
            call.respond(HttpStatusCode.BadRequest, guidePage(store, user.id, form, errors))
            return@post
        }
        store.addGuide(Guide(newId(), form.getValue("title"), form.getValue("category"), form.getValue("summary"), steps))
        call.respondRedirect("/it?done=guide")
    }
}

private fun flashMessage(done: String?): String? = when (done) {
    "alert" -> "Alert published. Everyone it is for will see it at the top of their home page."
    "ended" -> "Alert ended. It no longer shows to users."
    "guide" -> "Help guide published."
    else -> null
}

private fun alertPage(store: Store, userId: String, form: Map<String, String>, errors: List<String>) =
    PebbleContent(
        "it_alert_form.peb",
        model(
            "user" to store.user(userId),
            "active" to "it-alert",
            "services" to SERVICES,
            "severities" to SEVERITIES,
            "audiences" to AUDIENCES,
            "guides" to store.guides(),
            "form" to form,
            "errors" to errors,
        ),
    )

private fun guidePage(store: Store, userId: String, form: Map<String, String>, errors: List<String>) =
    PebbleContent(
        "it_guide_form.peb",
        model(
            "user" to store.user(userId),
            "active" to "it-guide",
            "categories" to GUIDE_CATEGORIES,
            "form" to form,
            "errors" to errors,
        ),
    )
