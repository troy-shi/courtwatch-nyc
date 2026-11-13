# CourtWatch NYC

Tennis court schedule synchronization and attendance reporting for Fort Greene Park. Final project for Introduction to Java (CS6103). The proposal is in [docs/proposal](docs/proposal/CourtWatch_NYC_Proposal_V11.docx); the implementation contract is [docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md).

## Status

First working version. The core flows run end to end with synthetic data, and the PostgreSQL concurrency and transaction tests pass. See [What is not done yet](#what-is-not-done-yet) before relying on any feature.

## Stack

- Java 17 (language level), Spring Boot 4.1.2, Spring Security
- PostgreSQL through plain JDBC (`JdbcClient`) with explicit transactions; Flyway migrations
- HTML, CSS, and vanilla JavaScript served by Spring Boot; Server-Sent Events for live updates
- Tests: JUnit 5, Spring Boot Test, MockMvc, and a real embedded PostgreSQL (`io.zonky.test:embedded-postgres`)

### Third-party libraries

All application logic is written for this project; these libraries come from Maven Central (versions in `pom.xml`):

| Library | Used for |
|---|---|
| Spring Boot starters: web MVC, JDBC, security, validation, mail, actuator, Flyway | HTTP server, `JdbcClient` and transactions, sign-in and CSRF, request validation, SMTP, health check, schema migrations |
| PostgreSQL JDBC driver, `flyway-database-postgresql` | Database access and migrations |
| `io.zonky.test:embedded-postgres` (test scope) | Real PostgreSQL for tests and the local demo without installing a database |
| JUnit 5, AssertJ, Spring Boot Test, Spring Security Test (test scope) | Tests |

## Run the demo (no database install needed)

Requirements: a JDK 17 or newer on `PATH` (or `JAVA_HOME`). Maven is downloaded by the wrapper.

```bash
./mvnw spring-boot:test-run
```

This starts a real PostgreSQL from bundled binaries on port 54329, applies the schema, seeds synthetic demo data, and serves the app at <http://localhost:8080> with the labeled `demo` profile. Stop it with Ctrl+C.

Demo data persists in `.courtwatch-demo/`. To reset the demo, stop the app and run:

```bash
rm -rf .courtwatch-demo
```

### Demo accounts (synthetic test values)

| Role | Email | Password | Permit |
|---|---|---|---|
| Administrator | `admin@courtwatch.test` | `demo-admin-2026` | ADMIN-DEMO-001 |
| Player | `avery@courtwatch.test` | `demo-player-2026` | TEST-1001 |
| Player | `blair@courtwatch.test` | `demo-player-2026` | TEST-1002 |

Today's sheet is published automatically in the demo profile. Seeded accounts skip email verification; anyone else registers on **Register** with an emailed code.

### Registration with an email code

Registering asks only for a name, email, and password: press **Email me a code**, then enter the six-digit code with the rest of the form. The server assigns the test permit number (`TEST-1001` to `TEST-9999`, from the PostgreSQL sequence `permit_number_seq`, skipping numbers already taken), shows it after registration, and the page header shows it afterwards. The code is stored only as an HMAC, expires after 10 minutes, allows 5 guesses, can be resent once a minute (at most 5 times an hour), and is consumed in the same transaction that creates the account.

To send real email, put SMTP settings in a `.env` file in the project folder (Git ignores it; the app reads it on start). For Gmail, turn on 2-Step Verification, create an App Password at <https://myaccount.google.com/apppasswords>, and use that 16-character password, not your Google password:

```
COURTWATCH_MAIL_HOST=smtp.gmail.com
COURTWATCH_MAIL_PORT=465
COURTWATCH_MAIL_SSL=true
COURTWATCH_MAIL_USERNAME=your-address@gmail.com
COURTWATCH_MAIL_PASSWORD=your-app-password
```

Other providers work the same way (for QQ Mail: `smtp.qq.com`, port 465, and the SMTP authorization code from QQ Mail settings).

Without a mail host, the demo profile prints the code in the server log and the page says so; outside the demo profile, registration is refused rather than left unverified.

### Five-minute demo path

1. Open the **Schedule** page in one window. The status shows "Live updates on".
2. In another window, sign in as Avery, open **Report**, choose a court and time, enter Blair (`TEST-1002`) as player 2, press **Use a synthetic test photo instead**, and send. Within a few seconds the report becomes `CONFIRMED` and the schedule window updates without a reload.
3. Send a second report for the same slot from Blair's account. It is kept and marked `CONFLICT`; the grid shows the slot as disputed.
4. Upload a normal photo (no synthetic text layer). It goes to **Admin → Reports waiting for review**, where the administrator sees the processed thumbnail and approves or rejects it.
5. As the administrator, record whole-sheet rows under **Transcribe the whole sheet** (booked or blank).
6. Use **Admin → Demo test clock** to move into a session, check in on **Check in**, then move past the session end. A pending `MISSED_CHECK_IN` warning appears for the player who did not check in; that player explains it on **Warnings**, and the administrator confirms or dismisses it.
7. Before a confirmed session starts, Avery presses **Cancel booking** under **My reports**. The slot frees up live; the administrator approves Blair's disputed report under **Admin → Disputed reports**, and every step appears in **Admin → Change log**.

## Changing things after a report

| Who | Can change | Limits |
|---|---|---|
| Player | Withdraw an open report (processing, waiting for review, or disputed) | Only their own reports |
| Player | Change the other players on an open report | Same rules as a new report; court and time need a new report and photo |
| Player | Cancel a confirmed booking | Only the reporter, and only strictly before the start time |
| Player | Name, password (needs the current password), email (needs a code sent to the new address; then sign in again) | Page **Account** |
| Player | See who booked a slot (names only, never permit numbers) | Select a booked slot on **Schedule** while signed in; visitors who are not signed in see no names |
| Player | Add their own session to a phone calendar (`.ics`) | **Check in → Add to calendar** |
| Administrator | Revoke a confirmed session at any time, with a reason; its open warnings are dismissed | **Admin → Confirmed sessions** |
| Administrator | Approve a disputed report instead (after the slot is freed) or reject it | Goes through the same constrained confirmation, so it can never overwrite an active session |
| Administrator | Record booked or blank rows, or clear an earlier blank row back to unknown | **Admin → Transcribe the whole sheet** |
| Administrator | Disable or re-enable player accounts | Not their own account and not other administrators |
| Administrator | Read the change log of every decision and change | **Admin → Change log** |

Players listed in a session get an email when it is confirmed, cancelled, or revoked, and a warned player gets one when the administrator decides. Each email is a background job stored in the same transaction as the change, so only committed changes are announced, and a failed send is retried. Without a mail server the emails go to the log.

Other pages: selecting an empty slot on **Schedule** opens **Report** with that court and time filled in; `kiosk.html` is a full-screen, self-updating view of today's grid for a screen at the courts. New accounts are signed in right after registration.

Nothing is deleted. A cancelled or revoked session keeps its row, players, and check-ins; only the court hours (`confirmed_slots`) are freed and the players are released for the day (a partial unique index counts only live participants). Cancellation, revocation, and confirmation all lock the report row before the session row, so they never deadlock, and the schedule page updates after each commit.

Location: the browser asks for real location. In the demo profile, if location is unavailable (for example on a phone over plain HTTP), the pages fall back to the configured venue center so the classroom demo works.

## Run against your own PostgreSQL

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

Add `-Dspring-boot.run.profiles=demo` for the demo profile. The venue area can be changed with `COURTWATCH_VENUE_LATITUDE`, `COURTWATCH_VENUE_LONGITUDE`, and `COURTWATCH_VENUE_RADIUS_METERS`. This path has not yet been tried against a separately installed PostgreSQL; only the embedded PostgreSQL has been tested.

## Tests

```bash
./mvnw test
```

All tests run against a real PostgreSQL started by the test suite; no Docker is needed. Current result: 50 tests, 0 failures. Tests use a recording mailer; no email is sent.

| Test class | What it proves |
|---|---|
| `ConcurrencyIntegrationTest` | 50 simultaneous report submissions are all stored; of 50 simultaneous confirmations for one slot exactly 1 wins and 49 become `CONFLICT`, with 0 lost |
| `ConfirmationRulesTest` | Automatic confirmation after background OCR; court mismatch and unreadable photos go to review; doubles conflict on the second hour leaves no partial first hour; one session per player per day; outside-venue reports are stored as rejected; transcription cannot overwrite a confirmed slot |
| `AttendanceIntegrationTest` | Check-in only strictly after start and before end; outside location rejected; duplicate check-ins idempotent; missed check-in creates one pending warning; explanation and administrator decision; audit row and notification job commit with the decision |
| `JobRecoveryTest` | A job left `RUNNING` by a crashed process is recovered and finished; failing jobs retry then become `FAILED`; concurrent claims never return the same job |
| `EvidenceAndSseTest` | Non-image uploads rejected; stored names cannot escape the evidence folder; SSE notifies only after commit; disconnected clients are removed; public grid shows no names or permits |
| `EmailVerificationTest` | Accounts are created only with the emailed code; the code is stored hashed, expires, allows 5 guesses, and is consumed with the account; resend cooldown and hourly limit; a failed send can be retried at once; 20 simultaneous code requests send exactly one email; assigned permits skip taken numbers, wrong guesses use none, and 20 simultaneous registrations get 20 distinct permits |
| `ModificationTest` | Cancel before start frees the slot and the day so an administrator can approve the disputed report instead; only the reporter, only before start; a withdrawn report is not revived by background processing; players can be changed only while open; revoke after the session dismisses open warnings; revoked sessions get no check-ins and no attendance jobs; 10 simultaneous cancellations end the session exactly once; clearing a blank row; disabled accounts cannot sign in or call the API; name, password, and verified email changes |
| `SchedulingFeaturesTest` | Registration signs the user in; signed-in players see who booked a slot without permit numbers, visitors get 401; calendar export only for the player's own session, with correct UTC times; confirmation, cancellation, and warning-decision emails; request ids on every response (unsafe ids replaced); five wrong passwords block sign-in for 15 minutes |
| `WebApiTest` | Registration assigns sequential unique permits and rejects a registered email in any case; peppered BCrypt login; 401/403 instead of redirects; CSRF required; multipart upload through the HTTP endpoint |

## Where each advanced concept lives

| Concept | Code |
|---|---|
| Networking / web | `*Controller` classes, `SecurityConfig`, static pages in `src/main/resources/static` |
| Server-Sent Events | `sse/SseRegistry` (thread-safe registry, heartbeat, dedicated broadcaster thread), `sse/ScheduleEvents` (publish after commit) |
| Multithreading and backpressure | `job/EvidenceExecutor` (bounded `ThreadPoolExecutor` + `ArrayBlockingQueue`), `job/JobDispatcher` (claims only what the pool can take), `ReportService` (503 + `Retry-After` when the queue is full) |
| Durable background jobs | `job/JobRepository` (`FOR UPDATE SKIP LOCKED`, lease-based restart recovery, retries), handlers in `report/`, `attendance/`, `warning/` |
| Changes after confirmation | `confirmation/SessionChangeService` (report row lock, then session row lock), `SessionRepository`, `V5__modifications.sql` |
| JDBC transactions | `confirmation/ConfirmationService` (`TransactionTemplate`; slot claim and conflict recording in separate transactions), `WarningService`, `CheckInService` |
| Database-enforced concurrency | `db/migration/V1__initial_schema.sql`, `V2__report_pipeline.sql`, `V4__permit_number_sequence.sql` (permit numbers from a sequence; unique slot rows, partial unique indexes for confirmed reports and accepted check-ins, one session per player per day) |
| Scheduled work | `attendance/AttendanceScheduler`, `JobDispatcher.scheduledPoll`, SSE heartbeat |
| Email verification | `verification/EmailVerificationService` (HMAC-hashed codes, row lock on guesses), `EmailVerificationRepository` (one conditional upsert enforces rate limits), `MailConfig` (SMTP or demo log) |
| Observability | `web/RequestIdFilter` (request id on every log line and in `X-Request-Id`; background jobs log as `job-<id>`) |
| Notifications | `notification/NotificationHandler` (durable jobs), `notification/MailConfig` (one `Mailer`: SMTP or log) |
| Password hashing | `account/PepperedPasswordEncoder` (BCrypt cost 12 + environment pepper), `account/LoginThrottle` (blocks repeated wrong passwords) |

## What is not done yet

- **Real handwriting recognition.** `ocr/DemoOcrEngine` only reads the text layer that synthetic test photos carry. Real camera photos always get zero confidence and go to an administrator. A Tesseract implementation of `OcrEngine` is not written.
- **HTTPS deployment.** The app runs locally over HTTP. Phone geolocation needs HTTPS outside `localhost`; the demo profile falls back to the configured venue center.
- **Live-camera enforcement.** The page asks for the camera (`capture`), but a browser cannot prove a photo was not chosen from the gallery.
- **Original uploads** are kept on disk (never served) with their metadata; only re-encoded copies are shown.
- **Real email in the demo** needs your own SMTP settings in `.env` (see above); otherwise emails are written to the log.
- **Sign-in throttling** is kept in memory, which suits this single-server prototype; several servers would need it in the database.
- **Optional proposal features** (formal appeals, seven-day restriction after three confirmed warnings, AI-assisted review, historical trends) are not started.
- **Checklist items not yet covered**: an HTTP-level SSE test, a formal accessibility pass, slides, a fallback recording, and a written grading-evidence matrix.

## Deviations from the implementation plan

- Tests and the local demo use embedded PostgreSQL binaries instead of Testcontainers, because this development machine has no Docker. It is still real PostgreSQL, so constraint, locking, and `SKIP LOCKED` behavior is the same.
- The plan mentions Spring Boot 3.x; the project skeleton already used Spring Boot 4.1.2, which was kept.

## Data rules

Do not commit `.env`, passwords, keys, real sheet photographs, or real names and permit numbers. Use synthetic data only. `uploads/` and `.courtwatch-demo/` are ignored by Git.
