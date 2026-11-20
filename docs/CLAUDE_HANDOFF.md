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
./mvnw test                   # 65 tests, all against a real embedded PostgreSQL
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
| Sessions | Confirm (doubles atomic), cancel by reporter before start, revoke by administrator (dismisses open warnings); ended sessions free slots and players through partial indexes | `confirmation/ConfirmationService`, `SessionChangeService`, `SessionRepository`, `V5` |
| Admin | Publish sheet, review, approve disputed reports instead, transcribe booked, blank, or clear rows, revoke sessions, disable accounts, change log | `admin/*`, `admin.html` |
| Attendance | Check-in strictly inside the session window with location; scheduled evaluation creates pending warnings; ended sessions skipped | `attendance/*`, `warning/*` |
| Pages | Court list (`index.html`: search, distance sort in the browser, welcome card, QR code), venue page with cover and grid, kiosk per venue with QR, explained location prompt with labeled demo fallback, calendar export (`.ics`), browser password saving | `static/js/app.js`, `grid.js`, `index.html`, `venue.html`, `kiosk.html`, `web/ShareController` |
| Notifications | Booking confirmed, cancelled, revoked, and warning decisions emailed through durable jobs; one `Mailer` (SMTP or log) | `notification/*` |
| Operations | Request id on every log line and in `X-Request-Id` (jobs log as `job-<id>`); closed SSE streams are not errors; clean shutdown order | `web/RequestIdFilter`, `web/ApiExceptionHandler`, `sse/SseRegistry` |

Tests (65): `ConcurrencyIntegrationTest`, `ConfirmationRulesTest`, `AttendanceIntegrationTest`, `JobRecoveryTest`, `EvidenceAndSseTest`, `WebApiTest`, `EmailVerificationTest`, `ModificationTest`, `SchedulingFeaturesTest`, `ReviewFixesTest`, `VenueAndProfileTest`, `SiteCodeTest`, `CourtWatchNycApplicationTests`.

## Gotchas

- `ConfirmationService` must not inject `JobDispatcher` (dependency cycle through `ReportProcessingHandler`); it only enqueues, and the 1-second poll picks the job up.
- Tests share one Spring context. `PostgresIntegrationTest` truncates tables, deletes test venues, and resets `RecordingMailer` (the `@Primary` `VerificationMailer` and `Mailer` in tests). `LoginThrottle` is in memory and is not reset, so throttle tests use their own email.
- The grid shows `CONFLICT` only for a confirmed booking contradicted by a later blank observation; disputed reports without a booking show as `UNKNOWN` with a count.
- Static files are served from `target/classes`; restart the demo (or copy the file there) to see HTML or JS edits.
- New Flyway migrations need `CourtWatchNycApplicationTests` updated (it counts applied migrations, now 9).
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
