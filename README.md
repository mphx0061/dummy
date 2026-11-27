# UniLeeds Replacement (Ktor)

A responsive web app that replaces the UniLeeds app, built with Ktor, Pebble templates and CSV files as storage (the project spec allows txt/csv instead of a database).

## Run it

You need JDK 17 or newer.

```bash
./gradlew run          # macOS / Linux
gradlew.bat run        # Windows
```

Open http://localhost:8080 and pick a demo user on the sign-in page. There is no real login (the spec says one isn't expected).

| User | Role | What to try |
|---|---|---|
| Amara Okafor | Student | Now/Next tab, announcements pop-up, week timetable, clashes, room search, rating |
| Tom Price | Student | A second student with different modules |
| Dr Helen Carter / Dr Sam Patel | Lecturer | Change a class's time or room, post an announcement |
| David Mensah | IT Services | Post and end outage alerts, write help guides |

### Demoing the Now tab outside class hours

The Now tab uses the real time. To pretend it's a particular time, set `DEMO_NOW` before running:

```bash
DEMO_NOW=2026-11-24T10:30 ./gradlew run              # macOS / Linux (a Tuesday, during COMP2211)
set DEMO_NOW=2026-11-24T10:30 && gradlew.bat run     # Windows cmd
```

## Run the tests

```bash
./gradlew test
```

- `TimetableLogicTest`: current/next class, minutes left, clashes, time validation
- `CsvTest`: CSV parsing and the CSV table
- `ApplicationTest`: end-to-end tests through the real routes (sign-in, Now tab, announcements pop-up, IT alerts, lecturer changes, clashes, room search, ratings). Each test copies `data/` to a temp folder, so your data is never changed.

## Features and where they live

| Feature | User story / source | Code |
|---|---|---|
| Now / Next tab on opening the app | Your idea + "see my next lecture as soon as I open the app" | `routes/StudentRoutes.kt` (`/`), `templates/home.peb` |
| Module announcements pop up on open | Your idea | `/`, `/announcements`, `templates/home.peb` |
| Timetable changes stand out | "changed lectures stand out", "notified when time or room changes" | Home page + `/timetable` |
| Whole week on one screen, add shifts / school run, clash warnings | Childcare and work stories | `/timetable`, `templates/timetable.peb` |
| Colour-code and tag your own events | "colour-code and tag activities" | `/timetable` |
| Search rooms by name or code, sign names, walking directions | Room search, signs, bus-stop directions stories | `/rooms`, `templates/rooms.peb` |
| Star rating for a lecture | "give each lecture a star rating" | `/ratings`, shown to lecturers on `/staff` |
| Lecturer changes time or room | "member of staff… change the time or room" | `routes/StaffRoutes.kt` |
| IT outage alerts and help guides | IT staff persona (David Mensah) | `routes/ItRoutes.kt` |
| Works on a phone | "works well on a small screen" | `static/style.css` (responsive layout) |

## Data files (`data/`)

`users.csv`, `enrolments.csv`, `sessions.csv`, `rooms.csv`, `events.csv`, `alerts.csv`, `guides.csv`, `announcements.csv`, `announcement_reads.csv`, `ratings.csv`. Edit them in any spreadsheet or text editor. In `rooms.csv` and `guides.csv`, steps are separated with `|`.

The seed data (modules, rooms, directions, announcements) is made up for the demo.

## Project layout

```
src/main/kotlin/uk/ac/leeds/unileeds/
  Application.kt          server setup, sessions, helpers
  data/                   CSV store and models
  logic/TimetableLogic.kt current/next class, clashes, validation
  routes/                 student, staff, IT and sign-in routes
src/main/resources/
  templates/              Pebble templates
  static/style.css        styles (responsive)
src/test/kotlin/...       tests
data/                     CSV "database"
```
