# CourtWatch NYC

Tennis court schedule synchronization and attendance reporting for NYC permit courts, starting with Fort Greene Park. Final project for Introduction to Java (CS6103). The proposal is in [docs/proposal](docs/proposal/CourtWatch_NYC_Proposal_V11.docx); [docs/REQUIREMENTS_TRACE.md](docs/REQUIREMENTS_TRACE.md) maps every assignment requirement and proposal promise to its code, test, and status.

**Live demo:** <https://77-113-144-116.sslip.io> (AWS Lightsail, HTTPS; demo profile with synthetic data and a test clock). Its accounts and passwords differ from the local demo below and are given out separately. Deployment: [docs/DEPLOY_LIGHTSAIL.md](docs/DEPLOY_LIGHTSAIL.md).

## Screenshots

Court sheet: confirmed bookings appear for everyone, live.

![Court sheet with confirmed singles and doubles bookings](docs/screenshots/1-court-sheet.png)

Report page: a booked hour is marked and cannot be picked.

![Report page with 16:00 marked as booked](docs/screenshots/2-report-booked-hour.png)

Administrator page: accounts, 20 per page; a row opens the account.

![Administrator account table](docs/screenshots/3-admin-accounts.png)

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
| ZXing `com.google.zxing:core` | Making QR codes (`web/ShareController`) and reading the day's sheet QR code from a report photo (`schedule/DailySheetCode`) |
| `io.zonky.test:embedded-postgres` (test scope) | Real PostgreSQL for tests and the local demo without installing a database |
| JUnit 5, AssertJ, Spring Boot Test, Spring Security Test (test scope) | Tests |

No front-end libraries, fonts, or CDNs are used: pages are plain HTML, CSS, and JavaScript written for this project. The photos in `static/img` (`courts-nyc.jpg`, `venues/fort-greene-park.jpg`) were taken by the author, and the icon was drawn for the project. The Maven wrapper (`mvnw`) comes from Apache Maven.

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

### Local demo accounts (synthetic test values)

Created when the local demo starts with empty data. The live demo uses other passwords.

| Role | Email | Password | Permit |
|---|---|---|---|
| Administrator | `admin@courtwatch.test` | `demo-admin-2026` | ADMIN-DEMO-001 |
| Players | `test1@gmail.com` … `test50@gmail.com` (name `testN`) | `demo-player-2026` | TEST1 … TEST50 |

Today's sheet is published automatically for every venue in the demo profile. Other players are added by an administrator under **Admin → Accounts**. Players sign in with their permit number or email.

### Accounts

There is no sign-up page: an administrator adds each player under **Admin → Accounts** (a table, 20 per page, with search) with the permit number, the name written on the sheet, and an email. A permit number and an email belong to one account; the database refuses a second one, also when two administrators add it at the same moment. The administrator chooses how the player gets a password:

- **In person:** the administrator types a password and tells the player.
- **Emailed link:** the player gets a link that sets the password once, within 24 hours, and signs them in. Only a SHA-256 hash of the link's secret is stored, and the secret sits after the `#`, so browsers never send it in a `Referer` or a server log. A new link replaces the old one.

Clicking a row opens the account: edit its details, set a new password or send a new link, disable or enable it, or delete it. **Delete** removes an account that never did anything; an account with reports, sessions, warnings, or changes keeps those records under "Deleted player" while its name, permit number, email, password, and picture are erased (the database refuses the removal, a savepoint undoes just that, and the erasing happens in the same transaction). Administrators cannot change themselves or another administrator there.

A player who forgot their password uses **Forgot your password?** on the sign-in page: with a permit number or email, the account gets the same kind of link by email. The page answers the same whether or not the account exists, so nobody can find out who has one, and one account gets at most one such email a minute (the check and the write are one SQL statement). Disabled and deleted accounts get nothing. Wrong passwords do not lock an account (removed 2026-12-10 at the user's request).

A permit number alone never signs anyone in, because it is written on the public paper sheet. A player who changes their email under **Account** confirms the new address with an emailed six-digit code: stored only as an HMAC, valid for 10 minutes, 5 guesses, resent at most once a minute and 5 times an hour, consumed in the same transaction that changes the address.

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

1. Open **Courts → Fort Greene Park** (the venue page) in one window. The court sheet shows "Live updates on"; below it, **Usually busy** charts the same weekday's past sheets (the demo seeds six weeks of synthetic history).
2. In another window, sign in as test1, open **Report**, choose a court and time, enter test2 (`TEST2`) as player 2, press **Use a synthetic test photo instead** (it shows today's sheet QR code), and send; when asked for the location in the demo, choose **Use the venue location (demo only)**. The page shows the report number and what happens next; within a few seconds the report becomes `CONFIRMED` under **My reports** and the venue window updates without a reload.
3. Sign in as test2 and open **Report** for the same court: that hour is greyed out as booked, and sending a report for it anyway is refused at once.
4. Upload a photo without the day's sheet QR code (any normal photo). It is rejected with the reason "No QR code found in the photo", so the player can retake it.
5. As the administrator, record whole-sheet rows under **Transcribe the whole sheet** (booked or blank).
6. Use **Admin → Demo test clock** to move into a session, check in on **Check in**, then move past the session end. A pending `MISSED_CHECK_IN` warning appears for the player who did not check in; that player explains it on **Warnings**, and the administrator confirms or dismisses it.
7. Before a confirmed session starts, test1 presses **Cancel booking** under **My reports** and writes a short reason, which the other players see in their email. Cancelling in time never counts as a warning. The slot frees up live; the administrator approves test2's disputed report under **Admin → Disputed reports**, and every step appears in **Admin → Change log**.

## Changing things after a report

| Who | Can change | Limits |
|---|---|---|
| Player | Withdraw an open report (processing, waiting for review, or disputed) | Only their own reports |
| Player | Change the other players on an open report | Same rules as a new report; court and time need a new report and photo |
| Player | Cancel a confirmed booking | Only the reporter, and only strictly before the start time |
| Player | Say the paper sheet and the app disagree about one court hour (signed on the sheet but free in the app, or empty on the sheet but booked in the app) | **Report → The sheet doesn't match the app**; same location and today's-QR-code checks as a booking; refused at once if the app already says what the sheet says; an administrator then decides |
| Player | Name, password (needs the current password), email (needs a code sent to the new address; then sign in again) | Page **Account** |
| Anyone | See who booked a slot | Select a booked slot on a venue page: display names and pictures for everyone, sheet names only for signed-in users, permit numbers never |
| Player | Add their own session to a phone calendar (`.ics`) | **Check in → Add to calendar** |
| Administrator | Revoke a confirmed session at any time, with a reason; its open warnings are dismissed | **Admin → Confirmed sessions** |
| Administrator | Approve a disputed report instead (after the slot is freed) or reject it | Goes through the same constrained confirmation, so it can never overwrite an active session |
| Administrator | Record booked or blank rows, or clear an earlier blank row back to unknown | **Admin → Transcribe the whole sheet** |
| Administrator | Agree with a sheet check after comparing its photo: **Mark booked** enters the hour as a sheet booking; **Free the hour** revokes the booking holding it and gives its reporter a pending warning; **signed by different players** does both. **Revoke and warn the reporter** on a confirmed session revokes it and gives its reporter a confirmed warning in one step | **Admin → Reports waiting for review**; or reject it, also as a suspected false report |
| Administrator | Disable or re-enable player accounts | Not their own account and not other administrators |
| Administrator | Read the change log of every decision and change | **Admin → Change log** |
| Administrator | See what waits for them: the number on the **Admin** link of every page and in the tab title (refreshed every 30 seconds), and **Admin → Needs your attention** with sheet checks, reports to review, disputed reports, and warnings or appeals, each linking to its section | `GET /api/admin/reports/inbox` |
| System | Pause a player's reporting for seven days after their third confirmed warning (counted from the latest one) | The proposal's optional rule; **Warnings** shows the pause and when it ends |
| Player | Appeal a confirmed warning once, with a reason; it keeps counting until decided | **Warnings → Send appeal**; the administrator upholds or overturns it under **Admin → Warnings and appeals to decide**, and that decision is final |

Players listed in a session get an email when it is confirmed, cancelled, or revoked, five minutes before a session they must check in to, and again when check-in opens; a warned player gets one when the administrator decides. Each email is a background job stored in the same transaction as the change, so only committed changes are announced, and a failed send is retried. Without a mail server the emails go to the log. For testing, `COURTWATCH_MAIL_REDIRECT_TO` in `.env` sends every email to one inbox you own and names the real recipient at the top, so demo players' made-up addresses never receive mail.

Other pages: **Courts** (`index.html`) lists the venues like a booking site, with search, today's hours (only today: these courts are booked on the day, at the courts), and **Use my location** to sort by distance (computed in the browser; the location is not sent). Each venue has its own page (`venue.html?v=<slug>`) with a cover photo, introduction, directions, and grid; selecting an empty slot opens **Report** with venue, court, and time filled in. An administrator sees **Publish this sheet** on a day that has none yet. **Usually busy** (the proposal's historical filling trends) shows, per hour, the average number of confirmed courts on the same weekday over the previous eight weeks of published sheets; only finished days count, and bookings nobody reported are not counted, which the page says. `kiosk.html?v=<slug>` is a full-screen, self-updating view for a screen at the courts, with a QR code to the report page. **Account** edits the public profile (display name, picture, short bio). Doubles take 4 to 8 players for one or two hours. Administrators add and edit venues under **Admin → Venues**.

Nothing is deleted. A cancelled or revoked session keeps its row, players, and check-ins; only the court hours (`confirmed_slots`) are freed and the players are released for the day (a partial unique index counts only live participants). Cancellation, revocation, and confirmation all lock the report row before the session row, so they never deadlock, and the schedule page updates after each commit.

Before a report is sent, the page asks once more whether the court and time are the line the player signed, since most wrong times are slips.

Day's sheet QR code: each venue's paper sheet for a day carries a printed QR code that opens the report page and holds the venue, the date, and an HMAC signature made with a server secret (`schedule/DailySheetCode`, `COURTWATCH_SHEET_SECRET`). A report is accepted only from inside the venue area, and the background job confirms it only if the photo shows that venue's QR code for today, decoded with ZXing. A photo without the code, of another day's or another venue's sheet, or with a code nobody signed is rejected with the reason, so the player can retake it at once; handwriting is not read. Sheets can be printed days ahead, one per day. Administrators get a day's code at `/api/admin/venues/{slug}/sheet-qr.svg?date=…`.

Location: before the browser's own prompt, the page explains why the location is needed (read once, not tracked). If the player says no, the report or check-in is not sent and the page explains how to allow it next time. In the demo profile the dialog also offers **Use the venue location (demo only)**, and the result says so. The QR code on **Courts** opens the site on a phone on the same Wi-Fi (`COURTWATCH_PUBLIC_URL` sets the address after deployment); phone browsers share location only over HTTPS.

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

Add `-Dspring-boot.run.profiles=demo` for the demo profile. Venues, their courts, hours, and areas are stored in the database and edited under **Admin → Venues**. This path has not yet been tried against a separately installed PostgreSQL; only the embedded PostgreSQL has been tested.

## Tests

```bash
./mvnw test
```

All tests run against a real PostgreSQL started by the test suite; no Docker is needed. Current result: 99 tests, 0 failures. Tests use a recording mailer; no email is sent.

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
| `SchedulingFeaturesTest` | Everyone sees display names, only signed-in users see sheet names, nobody sees permit numbers; calendar export only for the player's own session, with correct UTC times; confirmation, cancellation, and warning-decision emails; request ids on every response (unsafe ids replaced) |
| `ReviewFixesTest` | Fixes from the 2026-11-20 review: decompression bombs refused, abandoned jobs fail and their reports go to review, late approvals not tracked, transcription all-or-nothing, no duplicate emails on retry, disabled accounts not warned, player changes kept |
| `SheetCheckTest` | A sheet check that the sheet shows an hour booked is marked booked after review, after which nobody can book over it; one that the sheet line is empty revokes the wrong booking and gives its reporter one pending warning; one that other players signed revokes it and enters the sheet's booking; a check that agrees with the app is refused at once; checks from outside the area or with another day's sheet are rejected |
| `SheetCodeTest` | Each venue and day has its own signed code that opens the report page; another day, another venue, or unsigned text is refused with a reason; the code is read from a photo; reports are accepted up to 150 m from the courts and refused beyond |
| `VenueAndProfileTest` | Administrators add venues with their own courts, hours, and area; doubles with 4–8 players for one or two hours; avatars re-encoded and served publicly; QR codes only for this site's pages; **Usually busy** averages confirmed hours on the same weekday of finished days only |
| `WebApiTest` | Peppered BCrypt login with email or permit number; 401/403 instead of redirects; CSRF required; multipart upload through the HTTP endpoint; unknown addresses are a 404 (JSON for the API), not a server error; pages carry the browser security headers; the live-update stream delivers a `schedule` event over HTTP after a committed change |
| `LastSessionTest`, `schedule/VenueHoursTest` | Venues close at 22:00 (7a to 9p on the sheet): the 21:00 session is reported and confirmed at 21:10, and nothing starts at 22:00; a venue open until midnight ends its 23:00 session at 24:00; closing times that are not on the hour never schedule past closing |
| `evidence/EvidenceOrientationTest` | A phone photo stored sideways with an EXIF orientation tag is turned upright before it is checked; a photo without the tag is left alone |
| `CourtWatchNycApplicationTests` | All 20 migrations apply; Fort Greene's seeded address and point are its courts' corner (V11) |

## Where each advanced concept lives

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

## What is not done yet

- **Handwriting is not read.** A report is confirmed by location and the day's printed sheet QR code; names and permit numbers on the paper are kept in the photo for an administrator. The earlier text recognition and one-time on-site codes were removed (V17 drops their tables).
- **Location can be faked.** A player who spoofs the phone's location and photographs that day's real sheet would pass; administrators can still review photos and revoke sessions.
- **Permit ownership is checked by people.** Permit numbers and names are written on the public paper sheet, so players cannot claim a permit themselves: an administrator adds each account and is trusted to check the permit and the person. A real deployment would check against NYC Parks’ permit records. Check-in confirms the player’s own account, location, and time, not their face.
- **Gallery photos are allowed.** A photo from the gallery still has to show today's sheet QR code for that venue, so an older photo does not pass.
- **Original uploads** are kept on disk (never served) with their metadata; only re-encoded copies are shown.
- **Real email in the demo** needs your own SMTP settings in `.env` (see above); otherwise emails are written to the log.
- **Sign-in throttling** is kept in memory, which suits this single-server prototype; several servers would need it in the database.
- **Optional proposal features**: the seven-day restriction after three confirmed warnings, historical filling trends (**Usually busy**), and formal appeals of confirmed warnings are done; AI-assisted review is not started.
- **Checklist items not yet covered**: slides and a fallback recording. An automated accessibility check of every page (labels, control names, headings, duplicate ids, WCAG AA text contrast in dark and light mode) passes, and the court grid works with the keyboard; it is not a full audit with screen-reader users.

## Technical choices

- Tests and the local demo use embedded PostgreSQL binaries instead of Testcontainers, because this development machine has no Docker. It is still real PostgreSQL, so constraint, locking, and `SKIP LOCKED` behavior is the same.
- The project uses Spring Boot 4.1.2, the version its skeleton was generated with.

## Data rules

Do not commit `.env`, passwords, keys, real sheet photographs, or real names and permit numbers. Use synthetic data only. `uploads/` and `.courtwatch-demo/` are ignored by Git.
