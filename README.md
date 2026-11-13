# CourtWatch NYC

Tennis court schedule synchronization and attendance reporting for Fort Greene Park. Final project for Introduction to Java (CS6103). The proposal is in [docs/proposal](docs/proposal/CourtWatch_NYC_Proposal_V11.docx); the implementation contract is [docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md).

## Status

First working version. The core flows run end to end with synthetic data, and the PostgreSQL concurrency and transaction tests pass. See [What is not done yet](#what-is-not-done-yet) before relying on any feature.

## Stack

- Java 17 (language level), Spring Boot 4.1.2, Spring Security
- PostgreSQL through plain JDBC (`JdbcClient`) with explicit transactions; Flyway migrations
- HTML, CSS, and vanilla JavaScript served by Spring Boot; Server-Sent Events for live updates
- Tests: JUnit 5, Spring Boot Test, MockMvc, and a real embedded PostgreSQL (`io.zonky.test:embedded-postgres`)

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
| Player | `casey@courtwatch.test` | `demo-player-2026` | TEST-1003 |
| Player | `devon@courtwatch.test` | `demo-player-2026` | TEST-1004 |

Today's sheet is published automatically in the demo profile.

### Five-minute demo path

1. Open the **Schedule** page in one window. The status shows "Live updates on".
2. In another window, sign in as Avery, open **Report**, choose a court and time, enter Blair (`TEST-1002`) as player 2, press **Use a synthetic test photo instead**, and send. Within a few seconds the report becomes `CONFIRMED` and the schedule window updates without a reload.
3. Send a second report for the same slot from Blair's account. It is kept and marked `CONFLICT`; the grid shows the slot as disputed.
4. Upload a normal photo (no synthetic text layer). It goes to **Admin → Reports waiting for review**, where the administrator sees the processed thumbnail and approves or rejects it.
5. As the administrator, record whole-sheet rows under **Transcribe the whole sheet** (booked or blank).
6. Use **Admin → Demo test clock** to move into a session, check in on **Check in**, then move past the session end. A pending `MISSED_CHECK_IN` warning appears for the player who did not check in; that player explains it on **Warnings**, and the administrator confirms or dismisses it.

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

All tests run against a real PostgreSQL started by the test suite; no Docker is needed. Current result: 26 tests, 0 failures.

| Test class | What it proves |
|---|---|
| `ConcurrencyIntegrationTest` | 50 simultaneous report submissions are all stored; of 50 simultaneous confirmations for one slot exactly 1 wins and 49 become `CONFLICT`, with 0 lost |
| `ConfirmationRulesTest` | Automatic confirmation after background OCR; court mismatch and unreadable photos go to review; doubles conflict on the second hour leaves no partial first hour; one session per player per day; outside-venue reports are stored as rejected; transcription cannot overwrite a confirmed slot |
| `AttendanceIntegrationTest` | Check-in only strictly after start and before end; outside location rejected; duplicate check-ins idempotent; missed check-in creates one pending warning; explanation and administrator decision; audit row and notification job commit with the decision |
| `JobRecoveryTest` | A job left `RUNNING` by a crashed process is recovered and finished; failing jobs retry then become `FAILED`; concurrent claims never return the same job |
| `EvidenceAndSseTest` | Non-image uploads rejected; stored names cannot escape the evidence folder; SSE notifies only after commit; disconnected clients are removed; public grid shows no names or permits |
| `WebApiTest` | Registration uniqueness (email and permit, case-insensitive); peppered BCrypt login; 401/403 instead of redirects; CSRF required; multipart upload through the HTTP endpoint |

## Where each advanced concept lives

| Concept | Code |
|---|---|
| Networking / web | `*Controller` classes, `SecurityConfig`, static pages in `src/main/resources/static` |
| Server-Sent Events | `sse/SseRegistry` (thread-safe registry, heartbeat, dedicated broadcaster thread), `sse/ScheduleEvents` (publish after commit) |
| Multithreading and backpressure | `job/EvidenceExecutor` (bounded `ThreadPoolExecutor` + `ArrayBlockingQueue`), `job/JobDispatcher` (claims only what the pool can take), `ReportService` (503 + `Retry-After` when the queue is full) |
| Durable background jobs | `job/JobRepository` (`FOR UPDATE SKIP LOCKED`, lease-based restart recovery, retries), handlers in `report/`, `attendance/`, `warning/` |
| JDBC transactions | `confirmation/ConfirmationService` (`TransactionTemplate`; slot claim and conflict recording in separate transactions), `WarningService`, `CheckInService` |
| Database-enforced concurrency | `db/migration/V1__initial_schema.sql`, `V2__report_pipeline.sql` (unique slot rows, partial unique indexes for confirmed reports and accepted check-ins, one session per player per day) |
| Scheduled work | `attendance/AttendanceScheduler`, `JobDispatcher.scheduledPoll`, SSE heartbeat |
| Password hashing | `account/PepperedPasswordEncoder` (BCrypt cost 12 + environment pepper) |

## What is not done yet

- **Real handwriting recognition.** `ocr/DemoOcrEngine` only reads the text layer that synthetic test photos carry. Real camera photos always get zero confidence and go to an administrator. A Tesseract implementation of `OcrEngine` is not written.
- **HTTPS deployment.** The app runs locally over HTTP. Phone geolocation needs HTTPS outside `localhost`; the demo profile falls back to the configured venue center.
- **Administrator conflict resolution.** Administrators can see disputes, approve, and reject, but cannot revoke an already confirmed session to replace it.
- **Live-camera enforcement.** The page asks for the camera (`capture`), but a browser cannot prove a photo was not chosen from the gallery.
- **Original uploads** are kept on disk (never served) with their metadata; only re-encoded copies are shown.
- **Notifications** are written to the log; no email is sent.
- **Optional proposal features** (formal appeals, seven-day restriction after three confirmed warnings, AI-assisted review, historical trends) are not started.
- **Checklist items not yet covered**: correlation IDs on every log line (only unexpected errors have one), an HTTP-level SSE test, a formal accessibility pass, slides, a fallback recording, and a written grading-evidence matrix.

## Deviations from the implementation plan

- Tests and the local demo use embedded PostgreSQL binaries instead of Testcontainers, because this development machine has no Docker. It is still real PostgreSQL, so constraint, locking, and `SKIP LOCKED` behavior is the same.
- The plan mentions Spring Boot 3.x; the project skeleton already used Spring Boot 4.1.2, which was kept.

## Data rules

Do not commit `.env`, passwords, keys, real sheet photographs, or real names and permit numbers. Use synthetic data only. `uploads/` and `.courtwatch-demo/` are ignored by Git.
