# Requirements trace

Where each requirement of the assignment and each promise of the proposal (V11) is implemented, which test proves it,
and how to show it in the demo. Status is one of **Done**, **Partial** (with what is missing), **Changed** (done differently from the proposal, with why), or **Not done**.
Paths are under `src/main/java/nyu/cs6103/courtwatch/` unless they start with `src/` or `docs/`. Updated 2026-12-17.

## Assignment requirements

| Requirement | Status | Where | Proof |
|---|---|---|---|
| At least three advanced concepts | Done | Networking: `*Controller`, `sse/SseRegistry`; multithreading: `job/EvidenceExecutor`, `job/JobDispatcher`, `@Scheduled` jobs; JDBC with explicit transactions: `confirmation/ConfirmationService`, every `*Repository`; Spring Security: `config/SecurityConfig` | README, section "Advanced concepts: 4 of the course's 7" (code and proving test for each) |
| More than three-tier CRUD: multi-user concurrency and transactional atomicity | Done | Unique and partial unique indexes (`src/main/resources/db/migration/V1`, `V2`, `V5`, `V7`); doubles insert both hours in one transaction; jobs claimed with `FOR UPDATE SKIP LOCKED` | `ConcurrencyIntegrationTest` (50 simultaneous submissions and confirmations), `ConfirmationRulesTest` (no partial doubles), `ModificationTest` (10 simultaneous cancellations), `EmailVerificationTest` (20 simultaneous activations), `JobRecoveryTest` |
| A slot reserved by someone else is unavailable | Done | The report page greys out booked hours for the chosen court; `ScheduleService.requireFree` refuses a report for a held hour at once; for two reports sent at the same moment the `confirmed_slots` unique key lets only one win and keeps the other as `CONFLICT`, never overwriting | `ConfirmationRulesTest`, `ConcurrencyIntegrationTest` |
| Outside libraries are disclosed | Done | README, "Third-party libraries" | — |
| Five-minute presentation | Done | Presented on 2026-12-10 from Google Slides | Ten-minute walkthrough in the [user guide](https://troy-shi.github.io/courtwatch-nyc/guide/quick-test) |

## Proposal: schedule and reports

| Proposal says | Status | Where | Test / demo |
|---|---|---|---|
| An administrator publishes each day's sheet; every report links to it | Done | `schedule/ScheduleService.publish`; Admin → Bookings → Publish a day's sheet, or **Publish this sheet** on a venue page | `VenueAndProfileTest`, demo step 1 |
| Users register with name, permit, email, password; one account per permit | Changed: an administrator adds each account (Admin → Accounts) and gives the password in person or by an emailed one-time link; one account per permit and per email | `admin/AccountAdminService`, `account/AccountService.sendPasswordLink`, `V19` | `AccountAdminTest` |
| Report after signing: court, time, live photo, location; server receipt time is official | Done | `report/ReportService.submit` | `ConfirmationRulesTest`, `WebApiTest` (multipart upload) |
| Gallery photos are not accepted | Changed | Gallery photos are allowed, but the photo must show the QR code printed on that venue's sheet for today (`schedule/DailySheetCode`, signed with a server secret), so an older photo or another venue's sheet does not pass | `SheetCodeTest`, `ConfirmationRulesTest` |
| Confirmed only if location, time, and automated text recognition match | Changed | Location is checked on receipt (≤ 150 m) and the background job decodes the day's sheet QR code instead of reading handwriting; a match confirms at once, anything else is rejected with the reason | `SheetCodeTest`, `ConfirmationRulesTest`, `ConcurrencyIntegrationTest` |
| Unclear photos go to an administrator | Done | A photo that cannot be processed goes to Admin → To do → Reports waiting for review (`report/ReportProcessingHandler`) | `ConfirmationRulesTest` |
| Every report retained; one confirmed record per slot; no direct overwrite | Done | Append-only `reports`; unique `confirmed_slots` | `ConcurrencyIntegrationTest` |
| (Added) The sheet and the app disagree because someone entered the wrong time | Done | A confirm step before sending; **Report → The sheet doesn't match the app** sends a sheet check for any hour that has not ended, with location and today's QR code; an administrator compares the photo with the app, marks the hour booked, or warns a player they pick, with a reason, and can move the booking to the right line in the same transaction; the players are told at check-in (`report/ReportService.reportSheetCheck`, `admin/ReviewService`, `warning/WarningService.warn`, `V18`, `V24`–`V26`) | `SheetCheckTest` |
| Administrator transcribes a whole sheet, including people without the app | Done | `admin/TranscriptionService` (all rows checked before any is saved) | `ConfirmationRulesTest`, `ReviewFixesTest`, `ModificationTest` |
| Public grid: confirmed, observed blank, unknown, conflict, with observation times; missing uploads never mean free | Done | `schedule/GridService`, `static/js/grid.js` | `EvidenceAndSseTest` |
| One venue (Fort Greene Park), six courts, 7am–8pm | Changed | Several venues, each with its own courts, hours, and 150 m area, added, edited, and hidden by an administrator (Admin → Venues); the demo has Fort Greene Park, 6 MetroTech Center, and 370 Jay Street, all 07:00–22:00 (`schedule/Venue`, `V7`, `V15`, `V16`, `V21`, `V23`) | `VenueAndProfileTest`, `VenueHoursTest` |

## Proposal: participants, attendance, warnings

| Proposal says | Status | Where | Test / demo |
|---|---|---|---|
| Singles one hour, doubles two hours, one session per participant per day | Done (doubles extended to 4–8 players for one or two hours) | `report/Report.PlayType`, partial unique index on live participants (`V5`) | `ConfirmationRulesTest`, `VenueAndProfileTest` |
| Attendance tracked only when every player has an account | Done | `confirmation/ConfirmationService`, `attendance/CheckInService` | `AttendanceIntegrationTest` |
| Check-in strictly after start and before end, server time, with location | Done | `attendance/CheckInService` | `AttendanceIntegrationTest`, `LastSessionTest` |
| Missed check-ins create pending warnings; an administrator can warn any player directly, with a reason; explanations; only warnings an administrator decided count | Done | `attendance/AttendanceScheduler`, `warning/WarningService`, `admin/ReviewService` | `AttendanceIntegrationTest`, `SheetCheckTest` |

## Proposal: architecture and integrity

| Proposal says | Status | Where | Test / demo |
|---|---|---|---|
| Spring Boot server, salted and peppered BCrypt | Done | `account/PepperedPasswordEncoder` (cost 12) | `WebApiTest` |
| Authenticated HTTPS uploads | Done | Uploads are authenticated and CSRF-protected; the live demo runs over HTTPS on AWS Lightsail (Caddy, Let's Encrypt), see `docs/DEPLOY_LIGHTSAIL.md` | `WebApiTest` |
| SSE through a thread-safe client registry | Done | `sse/SseRegistry` (concurrent sets, dedicated broadcaster thread, heartbeat) | `EvidenceAndSseTest`, `WebApiTest` (stream over HTTP) |
| Bounded `ThreadPoolExecutor` with a blocking queue; retry response when full | Done | `job/EvidenceExecutor` (`ArrayBlockingQueue`, `AbortPolicy`); `ReportService` answers 503 with `Retry-After` | `BackpressureTest` (full queue: 503 and nothing stored; accepted once there is room), `JobRecoveryTest` |
| Scheduled jobs identify expired sessions | Done | `attendance/AttendanceScheduler` | `AttendanceIntegrationTest` |
| Plain JDBC repositories and explicit transactions | Done | `JdbcClient` in every repository, `TransactionTemplate` | All integration tests run on real PostgreSQL |
| Partial unique indexes: one confirmed record per slot, one per participant per day | Done | `V1`, `V2`, `V5` | `ConcurrencyIntegrationTest`, `ConfirmationRulesTest` |
| Doubles: both hours in one transaction | Done | `ConfirmationService` | `ConfirmationRulesTest` |
| Check-ins idempotent | Done | Partial unique index on accepted check-ins, `ON CONFLICT DO NOTHING` | `AttendanceIntegrationTest` |
| Warning decision, audit record, and notification job commit atomically | Done | `WarningService.decide` | `AttendanceIntegrationTest` |
| Jobs stored with the business change, claimed with row locks, resumed after restart | Done | `job/JobRepository` | `JobRecoveryTest`, `ReviewFixesTest` |
| SSE sent only after commit | Done | `sse/ScheduleEvents` | `EvidenceAndSseTest` |
| JUnit test: 50 concurrent reports, none lost, at most one confirmed | Done | — | `ConcurrencyIntegrationTest` |
| Tests for duplicate check-ins, time boundaries, recognition failures, rollback, restart recovery | Done | — | `AttendanceIntegrationTest`, `LastSessionTest`, `ConfirmationRulesTest`, `JobRecoveryTest` |
| Public pages omit names, permit numbers, precise locations, raw evidence | Partial (by design change) | Display names and avatars are public; names written on the sheet only for signed-in users; permit numbers only for administrators; evidence only for administrators | `SchedulingFeaturesTest`, `EvidenceAndSseTest` |

## Proposal: optional work

| Proposal says | Status | Where | Test / demo |
|---|---|---|---|
| Seven-day report restriction after three confirmed warnings | Done | `warning/WarningService.requireReportingAllowed`, checked in `ReportService` | `AttendanceIntegrationTest` |
| Historical filling trends | Done | `schedule/GridService.usuallyBusy`, venue page **Usually busy** | `VenueAndProfileTest`, demo step 1 |
| Formal appeals | Done | A confirmed warning can be appealed once (`warning/WarningService.appeal`, `V12__warning_appeals.sql`); the administrator upholds or overturns it, finally | `AttendanceIntegrationTest` |
| AI-assisted review | Not done | Real photos are reviewed by an administrator | — |

## Beyond the proposal

Multiple venues with an admin editor, public profiles, change of email with a code, kiosk view with QR code,
email notifications through durable jobs, request ids in logs, browser security headers, a custom 404 page, administrators
hiding a court without deleting its history (V21), and a revoke-and-warn action for bookings that do not match the sheet.
Details: README.
