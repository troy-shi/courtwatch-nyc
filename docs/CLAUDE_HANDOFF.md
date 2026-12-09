# Handoff

Read `docs/PROJECT_SUMMARY.md` first (in Chinese: the user's requirements, decisions, assignment requirements, and current features), then this file for the technical details, when continuing CourtWatch NYC in a new session (Claude, GPT, or Codex). Last updated 2026-11-20 on branch `feature/first-working-version`.

## Where things are

- **Code:** branch `feature/first-working-version`. `main` holds only the proposal (`docs/proposal/CourtWatch_NYC_Proposal_V11.docx`).
- **Built-in demo accounts:** GitHub issue #3 (pinned). Update it when seeded accounts change.
- **User's optimization list:** GitHub issue #1 (pinned). The user dictates items in chat; append each as a `- [ ]` line in the issue body (read the current body first, then `gh issue edit 1 --body-file`). Do not fix items until the user says the list is ready; then fix them all in one pass, tick them, and add the commit under "处理记录".
- **Requirements check and reference projects:** GitHub issue #2, with a checklist of borrowable ideas (ticked ones are done).
- **Implementation contract:** `docs/IMPLEMENTATION_PLAN.md`. **What users see:** `README.md`.

## Working rules from the user

1. No Claude attribution in commits or PRs (no `Co-Authored-By`, no "Generated with" line).
2. Keep code lean: extend existing classes and shared helpers rather than adding parallel ones; no unused imports.
3. After a larger change, give the user a short review list of features or logic that may be unnecessary or weak. Remove nothing until the user decides.
4. Synthetic data only. Never commit `.env`, passwords, keys, real names, real permit numbers, or real sheet photos.
5. The user writes in Chinese; answer in Chinese. Do not raise originality, page limits, or due dates.
6. Run `./mvnw test` before every commit and report the real result.

## Run and test

```bash
./mvnw spring-boot:test-run   # demo at http://localhost:8080 with embedded PostgreSQL (port 54329)
./mvnw test                   # 88 tests, all against a real embedded PostgreSQL
rm -rf .courtwatch-demo       # reset demo data (stop the server first)
```

- Demo accounts: `admin@courtwatch.test` / `demo-admin-2026`; 50 players `test1@gmail.com` … `test50@gmail.com` (name `testN`, permit `TESTN`) / `demo-player-2026`; seeding them takes about 20 s on a fresh `.courtwatch-demo`.
- Only one demo instance can run: it locks `.courtwatch-demo/postgres` and port 8080. A second, separate instance: `-Dspring-boot.run.jvmArguments="-Dcourtwatch.demo-dir=target/ui-check -Dcourtwatch.demo-db-port=54339" -Dspring-boot.run.arguments=--server.port=8081`.
- Stop with Ctrl+C (the app closes before the database). Closing the terminal tab may leave an orphan `postgres` process holding the lock.
- `.env` (Git-ignored) is read at start through `spring.config.import`. Without `COURTWATCH_MAIL_HOST`, the demo prints verification codes and notification emails to the log. Gmail needs an App Password; the user fills it in themselves.
- No Docker on the development machine, so tests use `io.zonky.test:embedded-postgres` instead of Testcontainers.
- The `gh` token lacks the `workflow` scope, so `.github/workflows` files cannot be pushed until the user runs `gh auth refresh -s workflow`.

## Architecture rules (still binding)

1. Plain JDBC (`JdbcClient`) with explicit transactions (`TransactionTemplate`). No JPA.
2. Reports are append-only evidence; only their status moves. Nothing is hard-deleted.
3. PostgreSQL constraints decide races: unique `confirmed_slots`, partial unique indexes for confirmed reports, accepted check-ins, and live participants per day.
4. Doubles insert both hourly slots in one transaction; a conflict on either rolls back everything.
5. Lock order everywhere: report row, then session row (confirmation, cancellation, revocation).
6. Background jobs are inserted in the same transaction as the change; workers claim with `FOR UPDATE SKIP LOCKED`; stale `RUNNING` jobs are requeued; a handler may own several job types (`JobHandler.jobTypes()`).
7. Server receipt time only; inject `Clock` (tests freeze it with `AdjustableClock`).
8. Warnings start pending; only an administrator's decision makes them count.
9. SSE is published only after commit (`ScheduleEvents.publishAfterCommit`).
10. Anyone may see players' display names and avatars; names written on the sheet only signed-in users; permit numbers only administrators.

## What is implemented

| Area | Behavior | Main code |
|---|---|---|
| Activation | Player enters their own permit number (unique, activated once), name, email, password; emailed 6-digit code (HMAC-stored, 10-minute expiry, 5 guesses, resend cooldown and hourly cap); signed in right after; welcome email job. Sign-in with email or permit number (`AccountRepository.findByLogin`). The V4 sequence is no longer used | `verification/EmailVerificationService`, `account/AuthController`, `config/SecurityConfig`, `V3` |
| Venues | `venues` table (courts, hours, area, cover, introduction); each published sheet belongs to one venue; admin add/edit; public list with per-hour summary; venue page and kiosk per venue | `schedule/Venue`, `VenueRepository`, `PublicScheduleController`, `admin/AdminVenueController`, `V7` |
| On-site code | `POST /api/reports/site-code` issues a 3-character one-time code inside the venue area (10 min, one report, same court and time, 6 per hour); submit requires `siteCodeId`; processing compares the code read from the photo; review shows the expected code. Synthetic photos carry `code=` | `report/ReportService.issueSiteCode`, `ReportProcessingHandler.mismatches`, `V9` |
| Profile | Display name (unique, public), avatar (re-encoded 256 px PNG, public), bio; sheet names only for signed-in users | `account/AccountService`, `AccountController`, `AvatarController`, `schedule/SlotDetailsController`, `V8` |
| Account | Change name, password (needs current one), email (needs a code; then sign in again); sign-in throttle (5 failures per login name and address in 15 minutes) | `account/AccountService`, `AccountController`, `LoginThrottle` |
| Reports | Multipart upload, geofence, magic-byte check, metadata stripping, demo OCR, auto-confirm or review; withdraw open reports; change players while open | `report/*`, `evidence/*`, `ocr/*` |
| Sessions | Confirm (doubles atomic), cancel by reporter before start (a reason is required and emailed to the players; never a warning), revoke by administrator (dismisses open warnings); ended sessions free slots and players through partial indexes | `confirmation/ConfirmationService`, `SessionChangeService`, `SessionRepository`, `V5` |
| Admin | Publish sheet, review, approve disputed reports instead, transcribe booked, blank, or clear rows, revoke sessions, disable accounts, change log | `admin/*`, `admin.html` |
| Attendance | Check-in strictly inside the session window with location; scheduled evaluation creates pending warnings; ended sessions skipped | `attendance/*`, `warning/*` |
| Pages | Court list (`index.html`: search, distance sort in the browser, welcome card, QR code), venue page with cover and grid, kiosk per venue with QR, explained location prompt with labeled demo fallback, calendar export (`.ics`), browser password saving | `static/js/app.js`, `grid.js`, `index.html`, `venue.html`, `kiosk.html`, `web/ShareController` |
| Notifications | Booking confirmed, cancelled, revoked, check-in reminders (5 minutes before and at the start, from `AttendanceScheduler.enqueueCheckInReminders`), and warning decisions emailed through durable jobs; one `Mailer` (SMTP or log), optionally redirected to one test inbox by `COURTWATCH_MAIL_REDIRECT_TO` | `notification/*` |
| Appeals | A player appeals a confirmed warning once (`POST /api/warnings/{id}/appeal`, status `APPEALED`, still counts); `WarningService.decide` on an appealed warning upholds (`CONFIRMED`, original `decided_at` kept) or overturns (`DISMISSED`); final | `warning/WarningService`, `V12` |
| Trends and pause | `GET /api/public/venues/{slug}/busy/{date}` (public endpoints accept only today, `ScheduleService.requireToday`): average confirmed courts per hour on the same weekday over the previous eight weeks of finished, published days (venue page "Usually busy"); three confirmed warnings pause reporting for seven days after the latest one (`WarningService.requireReportingAllowed`, checked when issuing a code and when submitting) | `schedule/GridService.usuallyBusy`, `ScheduleRepository.weekdayHistory`, `warning/WarningService` |
| Operations | Request id on every log line and in `X-Request-Id` (jobs log as `job-<id>`); closed SSE streams are not errors; clean shutdown order | `web/RequestIdFilter`, `web/ApiExceptionHandler`, `sse/SseRegistry` |

Tests (88): `ConcurrencyIntegrationTest`, `BackpressureTest`, `LastSessionTest`, `schedule/VenueHoursTest`, `ConfirmationRulesTest`, `AttendanceIntegrationTest`, `JobRecoveryTest`, `EvidenceAndSseTest`, `WebApiTest`, `EmailVerificationTest`, `ModificationTest`, `SchedulingFeaturesTest`, `ReviewFixesTest`, `VenueAndProfileTest`, `SiteCodeTest`, `CourtWatchNycApplicationTests`.

## Gotchas

- `ConfirmationService` must not inject `JobDispatcher` (dependency cycle through `ReportProcessingHandler`); it only enqueues, and the 1-second poll picks the job up.
- Tests share one Spring context. `PostgresIntegrationTest` truncates tables, deletes test venues, and resets `RecordingMailer` (the `@Primary` `VerificationMailer` and `Mailer` in tests). `LoginThrottle` is in memory and is not reset, so throttle tests use their own email.
- The grid shows `CONFLICT` only for a confirmed booking contradicted by a later blank observation; disputed reports without a booking show as `UNKNOWN` with a count.
- Static files are served from `target/classes`; restart the demo (or copy the file there) to see HTML or JS edits.
- New Flyway migrations need `CourtWatchNycApplicationTests` updated (it counts applied migrations, now 12).
- Fort Greene's courts are at DeKalb Ave & S. Portland Ave (NYC Parks facility listing); V11 fixed the earlier wrong "Washington Park" address and moved the point from the middle of the park to the middle of the six courts (OpenStreetMap). Check real-world facts against an official source before writing them into seed data.
- "Until midnight" is stored as `closes_at = 23:59:59.999999` (V10 had set it for Fort Greene; V13 moved Fort Greene back to 21:00 to match its paper sheet, 7a to 8p). Use `Venue.endHour()`, `closingLabel()` and `Venue.hasEnded(...)`; never add hours to a `LocalTime` for an end time (23:00 + 1 h wraps to 00:00). The admin form accepts `24:00`.
- `/api/public/config` returns `today` and `now` from the server clock; pages must use them, not the browser clock.
- Five design versions live in `css/app.css` as token sets on `<html data-design=...>` (court default, clean, clay, grass, editorial), each dark by default and light when the browser asks. `?design=clay` or the footer picker switches it (stored in localStorage). Chinese is an optional reading aid: `app.js` swaps English text nodes using the `ZH` table; English stays the source text.
- The user chose **Night Court** (the default, no `data-design` attribute) as the final design (2026-11-28). Its home hero and welcome screen use `static/img/courts-nyc.jpg`, a photo the user took (2026-12-09), so it may be committed and published. The older `static/img/hero.jpg` (a press photo with no known license) is no longer used; it stays in `.gitignore` together with `docs/design-variants/img/moment-a.jpg` and `moment-b.jpg`, and must never be committed or published.
- `index.html` opens with a start screen (`.intro`, styles at the end of `app.css`): the animation from `docs/design-variants/promo-f-tennis.html` on a scaled 1280 × 720 stage. It plays once per browser tab (sessionStorage `cw-intro`), only on screens at least 700 × 420; "Choose a court" or Escape closes it, and `/?intro` plays it again. Its text must stay true to the app (the example card's button is the real "Get on-site code").
- The demo seeder (`admin/DemoDataSeeder`) publishes today's sheet at start and every minute (so a demo left running past midnight still has one) and fills past days that have no sheet with six weeks of synthetic transcribed bookings for the busy chart; days with a real sheet are never touched.
- Shared front-end helpers in `app.js`: `renderHeader` also adds the skip link and the password Show/Hide buttons (safe to call twice); `CW.showErrors(form, box, error)` shows server field errors GOV.UK-style (fields found by id or `data-field`). Concurrent tests use `runTogether` from `PostgresIntegrationTest`.
- `SecurityConfig` sends a Content-Security-Policy that allows only same-site scripts, styles, and images (inline page scripts allowed). Loading anything from another site (a CDN, web fonts) needs the policy changed first.
- Unknown page addresses get `static/error/404.html`; only `/api/` paths get a JSON 404 (`ApiExceptionHandler.handleNoResource`).
- `PepperedPasswordEncoder` stores BCrypt of HMAC-SHA256(pepper, password), so passwords of any length work (BCrypt reads only 72 bytes); hashes made earlier as BCrypt(password + pepper) still match.
- `ocr/ClaudeOcrEngine` (`courtwatch.ocr.engine=claude`, needs `ANTHROPIC_API_KEY`) transcribes every line of a real sheet photo with `claude-haiku-5-5` (the user chose the cheapest model) through structured output, and picks the line whose on-site code matches; in the demo profile synthetic photos are still read locally. `ReportProcessingHandler.mismatches` needs every digit and the code exact, names only `NAME_SIMILARITY` (0.75, edit distance over letters).
- Printable sheet: `docs/print/sign-up-sheet.html` (source) and `courtwatch-sign-up-sheet.pdf`, two Letter pages laid out like the park's paper sheet (hour block 7a-8p, courts 1-6, names, permit, plus a CODE column), all blank. The Claude prompt describes this layout; on the server `COURTWATCH_OCR_CONFIDENCE_THRESHOLD=0.5`, because the model reports 0.6-0.85 even for clear writing and the exact digit and code checks are the real guard. Thinking is off by default (`courtwatch.ocr.claude-thinking`): measured 2-4 s per read instead of 5-9 s, same accuracy on test sheets. Report page shows a live progress card after Send; the grid marks a slot with a pending report as "Checking photo".
- Public demo (2026-12-09): AWS Lightsail in Ohio (us-east-2), 1 GB, Ubuntu 24.04, Caddy for HTTPS on `<ip-with-dashes>.sslip.io`. `deploy/lightsail/deploy.sh <ip> <key.pem>` builds, uploads, and restarts; see `docs/DEPLOY_LIGHTSAIL.md`. The SSH key stays outside the project.
- Job queue times (claim, lease, retry) use real time (`Clock.systemUTC()` in `JobDispatcher`, `CURRENT_TIMESTAMP` on enqueue); only business rules use the adjustable clock. Tests that age a job edit `available_at`/`claimed_at` with real time.
- Every player report needs an on-site code: tests use `siteCode(...)` / `submitMatchingSingles` (which embeds the code in the synthetic photo).
- Tests use `venue()` (Fort Greene, seeded by V7); `PostgresIntegrationTest` deletes other venues between tests.
- The demo OCR engine runs only with `courtwatch.ocr.engine=demo` (demo profile and tests); otherwise every photo goes to review.

## Waiting for the user's decision

Review list given on 2026-11-13; nothing removed yet:

1. Kiosk view, 2. calendar export, 3. change players, 4. change email, 5. clear blank row: possibly unnecessary.
6. ~~Permit numbers assigned by the app~~ Decided 2026-11-20: players activate their own permit.
7. Only the reporter can cancel; partners cannot.
8. ~~Who sees bookers~~ Decided 2026-11-20: display names and avatars public, sheet names for signed-in users.
9. Demo passwords: the user suggested one simple shared password; the app requires at least 8 characters, so `12345678` was proposed. Not changed yet.
10. The local demo database also holds two test venues (TEST Classroom, TEST Home, radius 200 m) added through the admin API; they are not in code and vanish on reset. Never commit the user's home location.

## Not done yet

- Real handwriting recognition (Tesseract via Tess4J needs Tesseract installed): the biggest gap against the proposal.
- HTTPS deployment (proposal milestone December 3–9).
- Administrator court blocking, presentation slides, fallback recording, GitHub Actions CI.
- Proposal V11 says users register with a test permit number; activation with the player's own permit now matches it again.
