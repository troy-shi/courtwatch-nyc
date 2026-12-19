# CourtWatch NYC

The paper sign-up sheet of NYC permit tennis courts, online. Players sign the sheet at the courts and report their line with a photo; the site checks the sheet's QR code and shows the court as booked on every page, live. Final project for Introduction to Java (CS6103).

**[▶ Live demo](https://77-113-144-116.sslip.io)** &nbsp;·&nbsp; **[User guide](https://troy-shi.github.io/courtwatch-nyc/)** &nbsp;·&nbsp; **[Ten-minute test](https://troy-shi.github.io/courtwatch-nyc/guide/quick-test)** &nbsp;·&nbsp; [Requirements trace](docs/REQUIREMENTS_TRACE.md) &nbsp;·&nbsp; [Proposal](docs/proposal/CourtWatch_NYC_Proposal_V11.docx) &nbsp;·&nbsp; [Presentation slides (Dec 10, 2026)](https://docs.google.com/presentation/d/10_sILcrJKV8B3IKAvfW7uPoBP_oGykcT4sOxTGqf5GM/edit)

| Sign in as | Permit | Password |
|---|---|---|
| Administrator | `ADMIN1` | `1` |
| Player | `TEST1` … `TEST50` | `1` |

Three venues are set up: Fort Greene Park, 6 MetroTech Center and 370 Jay Street. Away from the courts, the demo's **Use a synthetic test photo instead** and **Use the venue location (demo only)** stand in for a printed sheet and for being there.

<table>
<tr>
<td width="34%"><img src="site/public/screenshots/p04-court-sheet.jpg" alt="A venue's court sheet for today, updating live"></td>
<td><img src="site/public/screenshots/a02-sheet-check.jpg" alt="An administrator compares a player's photo of the sheet with the app"></td>
</tr>
<tr>
<td>Players: today's court sheet, live</td>
<td>Administrators: compare the photo with the app and decide</td>
</tr>
</table>

## Course requirements

| Requirement | How CourtWatch meets it | Where to see it |
|---|---|---|
| **1. At least three advanced concepts** | Four of the seven: multithreading, a database with JDBC transactions, networking, security | [Advanced concepts](#advanced-concepts-4-of-the-courses-7): each with its code and test |
| **2. More than CRUD: many users at once, all-or-nothing changes** | The database decides who gets an hour (unique indexes inside transactions); a doubles booking takes both of its hours or none | `ConcurrencyIntegrationTest`: of 50 confirmations for one hour at the same moment, exactly 1 wins and none is lost; `ConfirmationRulesTest` |
| **3. An hour someone else booked cannot be booked** | The report page greys it out, the server refuses it, and of two reports sent at once only one wins; the other is kept as a conflict, never overwriting | In the demo: book an hour as `TEST1`, then try the same hour as `TEST2`. Tests: `ConfirmationRulesTest`, `ConcurrencyIntegrationTest` |
| Outside libraries are disclosed | Every library and the one outside service, with what each is used for | [Stack → Third-party libraries](#stack) |

## How it works

```mermaid
flowchart LR
    A["Admin prints<br/>the sheet"] --> B["Players<br/>sign it"]
    B --> C["Photo<br/>report"]
    C --> D{"QR code<br/>OK?"}
    D -- yes --> E["Booked,<br/>live"]
    D -- no --> F["Refused"]
    E --> G["Check in"]
    G -- missed --> H["Warning"]
```

The photo counts only if it shows that venue's QR code for today and is sent from within 150 m. The site never reads handwriting: names and permit numbers stay in the photo for an administrator. When the paper and the app disagree, a player sends a sheet check and an administrator fixes the app.

## Advanced concepts: 4 of the course's 7

CourtWatch uses **multithreading**, **a database with JDBC transactions**, **networking** and **security**. Each one below: what it does, the code that does it, and the test that proves it.

### 1. Multithreading

Photos are checked by a fixed pool of background threads, so a player never waits on the upload. When the pool and its queue are full, the site answers "try again in a few seconds" instead of freezing.

```java
// job/EvidenceExecutor.java: a fixed number of worker threads, a bounded queue
this.queue = new ArrayBlockingQueue<>(config.queueCapacity());
this.pool = new ThreadPoolExecutor(config.workers(), config.workers(),
        0, TimeUnit.MILLISECONDS, queue,
        threads, new ThreadPoolExecutor.AbortPolicy());

// report/ReportService.java: refuse a new photo while the pool is full
if (!executor.hasCapacity()) {
    throw new RetryLaterException(
            "The server is busy processing photos. Please retry in a few seconds.", 5);
}
```

**Proved by** `BackpressureTest`: with the queue full, an upload gets `503` with `Retry-After` and nothing is stored.

### 2. Database with JDBC transactions

When many players claim the same court and hour at once, exactly one wins: each court hour is a unique row, and claiming it is one transaction. A doubles booking inserts both of its hours in that transaction, so it gets both or neither.

```sql
-- db/migration/V1__initial_schema.sql: one row per court hour
UNIQUE (schedule_id, court_number, slot_time)
```

```java
// confirmation/ConfirmationService.java
try {
    // one transaction: insert the hour rows
    return transactions.execute(status -> claim(reportId, actorId));
} catch (DuplicateKeyException duplicate) {
    // the unique row already exists: someone else holds the hour
    String reason = conflictReason(duplicate);
    return transactions.execute(status -> recordConflict(reportId, actorId, reason));
}
```

**Proved by** `ConcurrencyIntegrationTest`: 50 confirmations for one hour at the same moment end with exactly 1 booking and 49 conflicts, none lost.

### 3. Networking

The pages talk to REST endpoints, and a Server-Sent Events stream pushes every change: when one player books, the hour turns green on every open page without a refresh. The event is sent only after the booking is committed.

```java
// schedule/PublicScheduleController.java: today's live stream
@GetMapping(path = "/schedules/{date}/stream", produces = "text/event-stream")
public SseEmitter stream(
        @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
    schedules.requireToday(date);
    return sse.subscribe(date);
}

// sse/ScheduleEvents.java: tell open pages once the transaction has committed
public void afterCommit() {
    registry.broadcast(date, reason);
}
```

**Proved by** `EvidenceAndSseTest` (pages are told only after a commit) and `WebApiTest` (the event arrives over HTTP).

### 4. Security

Passwords are stored as BCrypt hashes keyed with a secret pepper that lives only on the server. Every change needs a CSRF token, and the admin pages need the administrator role.

```java
// account/PepperedPasswordEncoder.java: HMAC-SHA256 with the pepper, then BCrypt (cost 12)
public String encode(CharSequence rawPassword) {
    return bcrypt.encode(keyed(rawPassword));
}

// config/SecurityConfig.java
.csrf(csrf -> csrf.spa())
.requestMatchers("/api/admin/**").hasRole("ADMIN")
```

**Proved by** `WebApiTest`: peppered passwords sign in, a request without the CSRF token gets `403`, and a player calling an admin endpoint gets `403`.

Every assignment requirement and proposal promise, with its status and proof: [docs/REQUIREMENTS_TRACE.md](docs/REQUIREMENTS_TRACE.md).

<details>
<summary><b>Also in the code: background jobs, image processing, signed QR codes, and every file</b></summary>

| Concept | Code |
|---|---|
| Networking / web | `*Controller` classes, `SecurityConfig`, static pages in `src/main/resources/static`; deployed over HTTPS on a Lightsail server (`deploy/lightsail`) |
| Image processing and signed codes | `evidence/EvidenceProcessor` (EXIF orientation, re-encoding, thumbnails), `schedule/DailySheetCode` (HMAC-SHA256 token per venue and day, QR decoding with ZXing) |
| Server-Sent Events | `sse/SseRegistry` (thread-safe registry, heartbeat, dedicated broadcaster thread), `sse/ScheduleEvents` (publish after commit) |
| Multithreading and backpressure | `job/EvidenceExecutor` (bounded `ThreadPoolExecutor` + `ArrayBlockingQueue`), `job/JobDispatcher` (claims only what the pool can take), `ReportService` (503 + `Retry-After` when the queue is full) |
| Durable background jobs | `job/JobRepository` (`FOR UPDATE SKIP LOCKED`, lease-based restart recovery, retries), handlers in `report/`, `attendance/`, `warning/` |
| Changes after confirmation | `confirmation/SessionChangeService` (report row lock, then session row lock), `SessionRepository`, `V5__modifications.sql` |
| JDBC transactions | `confirmation/ConfirmationService` (`TransactionTemplate`; slot claim and conflict recording in separate transactions), `WarningService`, `CheckInService` |
| Database-enforced concurrency | `db/migration/V1__initial_schema.sql`, `V2__report_pipeline.sql`, `V7__venues.sql` (one sheet per venue and day; unique slot rows, partial unique indexes for confirmed reports and accepted check-ins, one session per player per venue and day) |
| Scheduled work | `attendance/AttendanceScheduler`, `JobDispatcher.scheduledPoll`, SSE heartbeat |
| Email verification | `verification/EmailVerificationService` (HMAC-hashed codes, row lock on guesses), `EmailVerificationRepository` (one conditional upsert enforces rate limits), `MailConfig` (SMTP or demo log) |
| Observability | `web/RequestIdFilter` (request id on every log line and in `X-Request-Id`; background jobs log as `job-<id>`) |
| Notifications | `notification/NotificationHandler` (durable jobs), `notification/MailConfig` (one `Mailer`: SMTP or log) |
| Password hashing | `account/PepperedPasswordEncoder` (BCrypt cost 12 + environment pepper) |
| Browser security headers | `config/SecurityConfig` (Content-Security-Policy: scripts, styles, and images only from this site, no framing; Referrer-Policy; Permissions-Policy for camera and location) |

</details>

## Run it locally

Requirements: JDK 17 or newer. No database or Docker install: a real PostgreSQL starts from bundled binaries.

```bash
./mvnw spring-boot:test-run   # the demo at http://localhost:8080, same accounts as above
./mvnw test                   # 117 tests, all against a real PostgreSQL
```

Demo data is kept in `.courtwatch-demo/`; stop the app and delete that folder to start empty. On a local copy the administrator's email is `admin@courtwatch.test` and the players' are `test1@player.com` … `test50@player.com`; on the live demo, the administrator (`zs3699@nyu.edu`) and TEST1 (`h2414890352@gmail.com`) use real inboxes.

<details>
<summary><b>Email settings</b></summary>

To send real email, put SMTP settings in a `.env` file in the project folder (Git ignores it; the app reads it on start). For Gmail, turn on 2-Step Verification, create an App Password at <https://myaccount.google.com/apppasswords>, and use that 16-character password, not your Google password:

```
COURTWATCH_MAIL_HOST=smtp.gmail.com
COURTWATCH_MAIL_PORT=465
COURTWATCH_MAIL_SSL=true
COURTWATCH_MAIL_USERNAME=your-address@gmail.com
COURTWATCH_MAIL_PASSWORD=your-app-password
```

Other providers work the same way (for QQ Mail: `smtp.qq.com`, port 465, and the SMTP authorization code from QQ Mail settings).

The demo players' `@player.com` addresses are made up, so email to them (and to `@courtwatch.test` and other reserved test domains such as `example.com`) is only written to the server log, and the pages say so; every other address gets real email. `COURTWATCH_MAIL_NEVER_TO` changes that list of made-up domains (comma separated), and `COURTWATCH_MAIL_ONLY_TO`, when set, limits real email to the addresses it lists. On the live demo, an account added with a real email address gets real codes and links, so a tester can try the emailed password link and **Forgot your password?** with their own inbox.
Without a mail host, the demo profile prints the code in the server log and the page says so; outside the demo profile, registration is refused rather than left unverified.

</details>

<details>
<summary><b>Run against your own PostgreSQL</b></summary>

Create a database and user, then set environment variables (Spring Boot does not read `.env` by itself; export them in your shell or IDE run configuration):

```bash
export COURTWATCH_DB_URL=jdbc:postgresql://localhost:5432/courtwatch
export COURTWATCH_DB_USER=courtwatch
export COURTWATCH_DB_PASSWORD=change-me
export COURTWATCH_PASSWORD_PEPPER=a-long-random-value
export COURTWATCH_ADMIN_EMAIL=admin@courtwatch.test
export COURTWATCH_ADMIN_PASSWORD=choose-a-test-password
./mvnw spring-boot:run
```

Add `-Dspring-boot.run.profiles=demo` for the demo profile. Venues, their courts, hours, and areas are stored in the database and edited under **Admin → Venues**. This path has not yet been tried against a separately installed PostgreSQL; only the embedded PostgreSQL has been tested.

</details>

## Stack

Java 17, Spring Boot 4.1.2 and Spring Security; PostgreSQL through plain JDBC (`JdbcClient`) with explicit transactions and Flyway migrations; HTML, CSS and vanilla JavaScript with Server-Sent Events; JUnit 5 and a real embedded PostgreSQL for tests. Deployed on AWS Lightsail ([docs/DEPLOY_LIGHTSAIL.md](docs/DEPLOY_LIGHTSAIL.md)).

<details>
<summary><b>Third-party libraries</b></summary>

All application logic is written for this project; these libraries come from Maven Central (versions in `pom.xml`):

| Library | Used for |
|---|---|
| Spring Boot starters: web MVC, JDBC, security, validation, mail, actuator, Flyway | HTTP server, `JdbcClient` and transactions, sign-in and CSRF, request validation, SMTP, health check, schema migrations |
| PostgreSQL JDBC driver, `flyway-database-postgresql` | Database access and migrations |
| ZXing `com.google.zxing:core` | Making QR codes (`web/ShareController`) and reading the day's sheet QR code from a report photo (`schedule/DailySheetCode`) |
| `io.zonky.test:embedded-postgres` (test scope) | Real PostgreSQL for tests and the local demo without installing a database |
| JUnit 5, AssertJ, Spring Boot Test, Spring Security Test (test scope) | Tests |

One outside web service is used: administrators' **Add a court** asks OpenStreetMap's free address search (Nominatim, `schedule/AddressLookup`) where a mailing address is. Only the address is sent, with the site's name; tests use saved answers instead of the network.

No front-end libraries, fonts, or CDNs are used: pages are plain HTML, CSS, and JavaScript written for this project. The photos in `static/img` (`courts-nyc.jpg`, `venues/fort-greene-park.jpg`) were taken by the author, and the icon was drawn for the project. The Maven wrapper (`mvnw`) comes from Apache Maven.

</details>

## What is not done yet

- **Handwriting is not read**: a booking is confirmed by location and the day's QR code; an administrator reads names from the photo.
- **Location can be faked**: a spoofed location with that day's real sheet would pass; administrators can still review photos and revoke sessions.
- **Permit ownership is checked by people**: an administrator adds each account; a real launch would check NYC Parks' permit records.
- **No fallback demo recording** yet.

<details>
<summary><b>Details of these limits</b></summary>

- **Handwriting is not read.** A report is confirmed by location and the day's printed sheet QR code; names and permit numbers on the paper are kept in the photo for an administrator. The earlier text recognition and one-time on-site codes were removed (V17 drops their tables).
- **Location can be faked.** A player who spoofs the phone's location and photographs that day's real sheet would pass; administrators can still review photos and revoke sessions.
- **Permit ownership is checked by people.** Permit numbers and names are written on the public paper sheet, so players cannot claim a permit themselves: an administrator adds each account and is trusted to check the permit and the person. A real deployment would check against NYC Parks’ permit records. Check-in confirms the player’s own account, location, and time, not their face.
- **Gallery photos are allowed.** A photo from the gallery still has to show today's sheet QR code for that venue, so an older photo does not pass.
- **Original uploads** are kept on disk (never served) with their metadata; only re-encoded copies are shown.
- **Real email on your own copy** needs SMTP settings in `.env` (see *Email settings* below); otherwise emails are written to the log.
- **Optional proposal features**: the seven-day restriction after three confirmed warnings, historical filling trends (**Usually busy**), and formal appeals of confirmed warnings are done; AI-assisted review is not started.
- **Checklist items not yet covered**: a fallback recording of the demo. An accessibility check of every page (labels, control names, headings, duplicate ids, WCAG AA text contrast in dark and light mode) was run during development, and the court grid works with the keyboard; it is not a full audit with screen-reader users.

</details>

## Reference

<details>
<summary><b>Tests: what each test class proves</b></summary>

| Test class | What it proves |
|---|---|
| `ConcurrencyIntegrationTest` | 50 simultaneous report submissions are all stored; of 50 simultaneous confirmations for one slot exactly 1 wins and 49 become `CONFLICT`, with 0 lost; the same race run end to end through the background worker pool also leaves exactly one booking |
| `BackpressureTest` | While the bounded photo pool and its queue are full, an upload gets 503 with `Retry-After` and nothing is stored; once there is room the same upload is accepted (its own Spring context with a one-worker, one-slot pool, so other tests cannot free a slot) |
| `ConfirmationRulesTest` | An hour someone already holds is refused at once (also as the second hour of doubles), while another court at that hour stays free; automatic confirmation once the background job finds today's sheet QR code; photos without it, of another day's sheet, or with a forged code are rejected with the reason; a photo that cannot be processed goes to review; doubles conflict on the second hour leaves no partial first hour; one session per player per venue and day; outside-venue reports are stored as rejected; transcription cannot overwrite a confirmed slot |
| `AttendanceIntegrationTest` | Check-in only strictly after start and before end; outside location rejected; duplicate check-ins idempotent, also 10 at the same moment; missed check-in creates one pending warning; explanation and administrator decision; audit row and notification job commit with the decision; check-in reminders five minutes before the start and when check-in opens, each once, and none for untracked sessions; three confirmed warnings of any kind pause reporting (code and report) until seven days after the latest one; a confirmed warning can be appealed once, still counts while open, and an overturned appeal lifts the pause |
| `JobRecoveryTest` | A job left `RUNNING` by a crashed process is recovered and finished; failing jobs retry then become `FAILED`; concurrent claims never return the same job |
| `EvidenceAndSseTest` | Non-image uploads rejected; stored names cannot escape the evidence folder; SSE notifies only after commit; disconnected clients are removed; public grid shows no names or permits |
| `AccountAdminTest` | An added player signs in with a password given in person; the emailed link sets the password once, signs the player in, stops working after 24 hours, and is replaced by a newer link; editing and password resets; delete removes an unused account and erases a used one while its report and session stay, and the freed permit can be added again; administrators cannot change themselves or each other; of 20 simultaneous adds of one permit exactly one succeeds; the list comes 20 per page; **Forgot your password?** answers the same for unknown, disabled, and real accounts, emails a real one at most once a minute, and only the newest link works; wrong passwords never lock an account |
| `EmailVerificationTest` | An email change needs the code sent to the new address; the code is stored hashed, expires, allows 5 guesses, and is consumed with the change; an address in use gets no code; resend cooldown and hourly limit; a failed send can be retried at once; 20 simultaneous code requests send exactly one email |
| `ModificationTest` | Cancel before start frees the slot and the day so an administrator can approve the disputed report instead; only the reporter, only before start, and only with a reason; a withdrawn report is not revived by background processing; players can be changed only while open; revoke after the session dismisses open warnings; revoked sessions get no check-ins and no attendance jobs; 10 simultaneous cancellations end the session exactly once; clearing a blank row; disabled accounts cannot sign in or call the API; name, password, and verified email changes |
| `SchedulingFeaturesTest` | Everyone sees display names, only signed-in users see sheet names, nobody sees permit numbers; confirmation, cancellation, and warning-decision emails; request ids on every response (unsafe ids replaced) |
| `ReviewFixesTest` | Fixes from a code review: decompression bombs refused, abandoned jobs fail and their reports go to review, late approvals not tracked, transcription all-or-nothing, no duplicate emails on retry, disabled accounts not warned, player changes kept |
| `SheetCheckTest` | An hour signed on the sheet but free in the app is marked booked, after which nobody can book over it; a mismatch warns the player the administrator chose, at once and only once per booking, and keeps the booking or moves it to the right line; a move that cannot happen (taken, ended, or a booking that changed) changes nothing and warns nobody; a move and a new booking racing for one hour never both get it; both players are told at check-in; a wrong check is turned down and its sender warned; checks from outside the area or with another day's sheet are rejected |
| `SheetCodeTest` | Each venue and day has its own signed code that opens the report page; another day, another venue, or unsigned text is refused with a reason; the code is read from a photo; reports are accepted up to 150 m from the courts and refused beyond |
| `VenueAndProfileTest` | Administrators add venues with their own courts, hours, and area; doubles with 4–8 players for one or two hours; avatars re-encoded and served publicly; QR codes only for this site's pages; **Usually busy** averages confirmed hours on the same weekday of finished days only |
| `WebApiTest` | Peppered BCrypt login with email or permit number; 401/403 instead of redirects; CSRF required; multipart upload through the HTTP endpoint; unknown addresses are a 404 (JSON for the API), not a server error; pages carry the browser security headers; the live-update stream delivers a `schedule` event over HTTP after a committed change |
| `LastSessionTest`, `schedule/VenueHoursTest` | Venues close at 22:00 (7a to 9p on the sheet): the 21:00 session is reported and confirmed at 21:10, and nothing starts at 22:00; a venue open until midnight ends its 23:00 session at 24:00; closing times that are not on the hour never schedule past closing |
| `evidence/EvidenceOrientationTest` | A phone photo stored sideways with an EXIF orientation tag is turned upright before it is checked; a photo without the tag is left alone |
| `MailConfigTest` | Real inboxes get real email; made-up demo addresses (`player.com`, `courtwatch.test`) and reserved test domains are only logged; an optional allow-list still limits real email; the app knows which is which |
| `WarningReviewTest` | A warning card names the player and shows the right sheet photo (the booking's photo for a missed check-in, never an unrelated one); confirming for another chosen player moves the warning to them; the last five decisions survive a reload and leave out open appeals |
| `CourtWatchNycApplicationTests` | All 26 migrations apply; Fort Greene's seeded address and point are its courts' corner (V11) |

</details>

<details>
<summary><b>What players and administrators can change</b></summary>

| Who | Can change | Limits |
|---|---|---|
| Player | Withdraw an open report (processing, waiting for review, or disputed) | Only their own reports |
| Player | Change the other players on an open report | Same rules as a new report; court and time need a new report and photo |
| Player | Cancel a confirmed booking | Only the reporter, and only strictly before the start time |
| Player | Say the paper sheet and the app disagree about one court hour: choose the hour, send a photo of today's sheet, and add a note if useful | **Report → The sheet doesn't match the app**; same location and today's-QR-code checks as a booking; an administrator then decides |
| Player | Name, password (needs the current password), email (needs a code sent to the new address; then sign in again) | **My account → Settings** |
| Anyone | See who booked a slot | Select a booked slot on a venue page: display names and pictures for everyone, sheet names only for signed-in users, permit numbers never |
| Administrator | Revoke a confirmed session at any time, with a reason; its open warnings are dismissed | **Admin → Bookings** |
| Administrator | Approve a disputed report instead (after the slot is freed) or reject it | Goes through the same constrained confirmation, so it can never overwrite an active session |
| Administrator | Record booked or blank rows, or clear an earlier blank row back to unknown | **Admin → Bookings → Transcribe the whole sheet** |
| Administrator | Print the day's paper sheet, or save it as a PDF, with that day's signed QR code (US Letter; today's or a later day's) | **Print the paper sheet** on a venue page, or **Admin → Bookings**. Players never see it, and the server refuses them the code, so nobody can print a sheet at home |
| Administrator | Decide a sheet check by comparing its photo with what the app shows: **Nothing to fix**, **It is signed: mark booked** (the app shows the hour free), or **Warn** | **Admin → To do → Sheet checks** |
| Administrator | Warn any player: search by name, email, or permit, choose the reason (mismatch or wrong report), and add a comment. It counts at once, and the player can appeal it once. A warning closes the report it is about. The handwriting is not read, so the booking stays where it is, unless the administrator can read the right line on the photo and moves the booking there while it has not ended; the warning and the move happen together or not at all. At check-in, a window tells the players to go to the court on the paper sheet | **Warn** on a sheet check or a report, or **Warn a player** under **Admin → To do**; **Revoke and warn the reporter** under **Admin → Bookings** |
| Administrator | Disable or re-enable player accounts | Not their own account and not other administrators |
| Administrator | Read the change log of every decision and change | **Admin → Change log** |
| Administrator | See what waits for them: the number on the **Admin** link of every page and in the tab title (refreshed every 30 seconds), and **Admin → To do** with sheet checks, reports to review, disputed reports, and warnings or appeals, each linking to its section | `GET /api/admin/reports/inbox` |
| System | Pause a player's reporting for seven days after their third confirmed warning (counted from the latest one) | The proposal's optional rule; **Warnings** shows the pause and when it ends |
| Player | Appeal a confirmed warning once, with a reason; it keeps counting until decided | **Warnings → Send appeal**; the administrator upholds or overturns it under **Admin → To do**, and that decision is final |

Players listed in a session get an email when it is confirmed, cancelled, or revoked, five minutes before a session they must check in to, and again when check-in opens; a warned player gets one when the administrator decides. Each email is a background job stored in the same transaction as the change, so only committed changes are announced, and a failed send is retried. Without a mail server the emails go to the log, and so do emails to the made-up demo addresses.

Other pages: **Courts** (`index.html`) lists the venues like a booking site, with search, today's hours (only today: these courts are booked on the day, at the courts), and **Use my location** to sort by distance (computed in the browser; the location is not sent). Each venue has its own page (`venue.html?v=<slug>`) with a cover photo, introduction, directions, and grid; selecting an empty slot opens **Report** with venue, court, and time filled in. An administrator sees **Publish this sheet** on a day that has none yet. **Usually busy** (the proposal's historical filling trends) shows, per hour, the average number of confirmed courts on the same weekday over the previous eight weeks of published sheets; only finished days count, and bookings nobody reported are not counted, which the page says. `kiosk.html?v=<slug>` is a full-screen, self-updating view for a screen at the courts, with a QR code to the report page. **My account** edits the public profile (display name, picture, short bio). Doubles take 4 to 8 players for one or two hours. Administrators add and edit venues under **Admin → Venues**.

Nothing is deleted. A cancelled or revoked session keeps its row, players, and check-ins; only the court hours (`confirmed_slots`) are freed and the players are released for the day (a partial unique index counts only live participants). Cancellation, revocation, and confirmation all lock the report row before the session row, so they never deadlock, and the schedule page updates after each commit.

Before a report is sent, the page asks once more whether the court and time are the line the player signed, since most wrong times are slips.

Day's sheet QR code: each venue's paper sheet for a day carries a printed QR code that opens the report page and holds the venue, the date, and an HMAC signature made with a server secret (`schedule/DailySheetCode`, `COURTWATCH_SHEET_SECRET`). A report is accepted only from inside the venue area, and the background job confirms it only if the photo shows that venue's QR code for today, decoded with ZXing. A photo without the code, of another day's or another venue's sheet, or with a code nobody signed is rejected with the reason, so the player can retake it at once; handwriting is not read. Sheets can be printed days ahead, one per day. Administrators get a day's code at `/api/admin/venues/{slug}/sheet-qr.svg?date=…`.

Location: before the browser's own prompt, the page explains why the location is needed (read once, not tracked). If the player says no, the report or check-in is not sent and the page explains how to allow it next time. In the demo profile the dialog also offers **Use the venue location (demo only)**, and the result says so. The QR code on **Courts** opens the site on a phone on the same Wi-Fi (`COURTWATCH_PUBLIC_URL` sets the address after deployment); phone browsers share location only over HTTPS.

</details>

<details>
<summary><b>Accounts and passwords</b></summary>

There is no sign-up page: an administrator adds each player under **Admin → Accounts** (a table, 20 per page, with search) with the permit number, the name written on the sheet, and an email. A permit number and an email belong to one account; the database refuses a second one, also when two administrators add it at the same moment. The administrator chooses how the player gets a password:

- **In person:** the administrator types a password and tells the player.
- **Emailed link:** the player gets a link that sets the password once, within 24 hours, and signs them in. Only a SHA-256 hash of the link's secret is stored, and the secret sits after the `#`, so browsers never send it in a `Referer` or a server log. A new link replaces the old one.

Clicking a row opens the account: edit its details, set a new password or send a new link, disable or enable it, or delete it. **Delete** removes an account that never did anything; an account with reports, sessions, warnings, or changes keeps those records under "Deleted player" while its name, permit number, email, password, and picture are erased (the database refuses the removal, a savepoint undoes just that, and the erasing happens in the same transaction). Administrators cannot change themselves or another administrator there.

A player who forgot their password uses **Forgot your password?** on the sign-in page: with a permit number or email, the account gets the same kind of link by email. Administrators cannot reset a password this way, so an inbox alone never opens the Admin page. The page answers the same whether or not the account exists, so nobody can find out who has one, and one account gets at most one such email a minute (the check and the write are one SQL statement). Disabled and deleted accounts get nothing. Wrong passwords do not lock an account.

A permit number alone never signs anyone in, because it is written on the public paper sheet. A player who changes their email under **My account → Settings** confirms the new address with an emailed six-digit code: stored only as an HMAC, valid for 10 minutes, 5 guesses, resent at most once a minute and 5 times an hour, consumed in the same transaction that changes the address.

</details>

<details>
<summary><b>Technical choices and data rules</b></summary>

- Tests and the local demo use embedded PostgreSQL binaries instead of Testcontainers, because this development machine has no Docker. It is still real PostgreSQL, so constraint, locking, and `SKIP LOCKED` behavior is the same.
- The project uses Spring Boot 4.1.2, the version its skeleton was generated with.

Do not commit `.env`, passwords, keys, real sheet photographs, or real names and permit numbers. Use synthetic data only. `uploads/` and `.courtwatch-demo/` are ignored by Git.

</details>
