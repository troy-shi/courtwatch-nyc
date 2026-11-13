# CourtWatch NYC Implementation Plan

## 1. Purpose

CourtWatch NYC is a Java web application for publishing verified same-day tennis court schedule observations at Fort Greene Park. It combines evidence upload, location and time validation, OCR-assisted review, conflict-safe schedule confirmation, attendance check-in, and warning review.

This document is the implementation contract for the project. It separates requirements stated by the instructor from quality targets inferred for a strong final submission.

## 2. What the instructor explicitly requires

The course handout requires the final project to:

- be an original project and not one of the prohibited games;
- use at least three advanced concepts from class or independent study;
- go beyond a simple three-tier CRUD system;
- address multi-user concurrency and transactional atomicity;
- be submitted as source code and demonstrated in a short presentation.

The handout does not provide a numeric grading rubric or point allocation. The checklist in section 10 is therefore a high-quality submission target, not an official scoring table.

## 3. Scope for the final submission

### Required user flows

1. A player creates one account linked to one synthetic permit number and signs in.
2. An administrator publishes a schedule for a date.
3. The public page shows six courts from 7:00 a.m. to 8:00 p.m. with confirmed, observed blank, unknown, and conflict states.
4. A signed-in player selects a session, supplies participant information, captures evidence, and submits current location.
5. The server validates time and location, stores the evidence safely, and queues OCR processing.
6. OCR results either confirm the report, reject it, or send it to administrator review.
7. Conflicting reports are retained, but database constraints allow at most one confirmed record per court slot.
8. An administrator can transcribe a whole paper sheet, review uncertain reports, and resolve conflicts.
9. Eligible participants check in during the session using their own accounts and current location.
10. A scheduled job creates pending attendance warnings; users may explain them and administrators make the final decision.
11. Open schedule pages receive live updates through Server-Sent Events (SSE).

### Explicit non-goals

- No integration with the real NYC Parks permit system.
- No real names, permit numbers, or paper-sheet photographs in the repository.
- No online reservation of physical courts; the app reports observations of the paper sheet.
- No promise that missing data means a court is available.
- No production-grade cloud deployment is required for the course demo.

## 4. Architecture

```text
Mobile/desktop browser
  HTML + CSS + JavaScript
  camera capture + geolocation
            |
            | HTTPS/JSON, multipart upload, SSE
            v
Spring Boot application (Java 17)
  controllers -> services/rules -> JDBC repositories
  bounded evidence worker pool
  scheduled durable-job dispatcher
            |
            +--> PostgreSQL (authoritative data and job state)
            +--> local evidence directory (photos and thumbnails)
            +--> OCR adapter (fake/demo adapter first, Tesseract adapter optional)
```

The application will be one deployable Spring Boot process. Keeping one process makes the project reliable to run during a classroom demo while still demonstrating networking, concurrency, background processing, transactions, and database design.

## 5. Technology choices

- Java 17 language and runtime target.
- Spring Boot 3.x for HTTP, validation, security integration, scheduling, and SSE endpoints.
- Maven Wrapper so no global Maven installation is needed.
- Plain JDBC with explicit SQL and transaction boundaries; no JPA/Hibernate.
- PostgreSQL for constraints, partial unique indexes, row locking, and transaction tests.
- Flyway for repeatable schema migration.
- BCrypt plus an environment-provided pepper for password storage.
- JUnit 5, Spring Boot Test, and Testcontainers for integration and concurrency tests.
- Vanilla HTML, CSS, and JavaScript served by Spring Boot.

### Development database decision

Use Testcontainers for automated integration tests and a normal PostgreSQL instance for interactive development. If Docker is unavailable, the application can run against Postgres.app. H2 will not be used as the main substitute because its locking, index, and transaction behavior would not prove the PostgreSQL-specific concurrency guarantees.

### OCR decision

OCR is behind an `OcrEngine` interface. A deterministic demo engine will make the complete workflow testable on every computer. A Tesseract implementation is an enhancement after the core transaction and concurrency rules work. OCR output never bypasses server-side validation or database constraints.

## 6. Advanced concepts demonstrated

### A. Networking and live updates

- Authenticated HTTP endpoints accept JSON and multipart evidence uploads.
- An SSE endpoint maintains a thread-safe client registry and broadcasts schedule changes.
- Slow or disconnected clients are removed without blocking report processing.

### B. Multithreading and backpressure

- Evidence processing runs in a bounded `ThreadPoolExecutor`.
- The queue size and worker count are configured explicitly.
- A full queue returns a retryable response instead of consuming unlimited memory.
- Worker failures are recorded in durable job state and do not kill request threads.

### C. JDBC transactions and atomicity

- Singles confirmation claims one slot in one transaction.
- Doubles confirmation claims two adjacent slots atomically; either both succeed or neither does.
- Check-in acceptance and warning-state changes use explicit transactions.
- Repository code uses prepared statements and maps SQL errors to domain outcomes.

### D. Multi-user concurrency

- A partial unique index permits at most one confirmed record for each date/court/hour.
- Reports are append-only evidence; losing reports become conflicts rather than being overwritten.
- Durable jobs are claimed with row locks so two workers cannot process the same job simultaneously.
- Integration tests start many simultaneous submissions and verify the invariant.

### E. Scheduled durable work

- Scheduled polling finds due sessions and enqueues attendance evaluation jobs.
- Job rows retain status, attempts, timestamps, and errors so work survives application restarts.
- Processing is idempotent: retrying a completed logical action does not duplicate warnings.

## 7. Data model

The first migration will define:

- `accounts`: identity, unique email, unique synthetic permit number, password hash, role, status.
- `published_schedules`: one venue/date publication and administrator audit information.
- `reports`: every player or administrator observation, selection, location result, receipt time, and review state.
- `evidence_files`: safe server filename, media metadata, checksum, and processing state.
- `ocr_results`: extracted fields, confidence values, and raw diagnostic output.
- `confirmed_sessions`: one logical singles or doubles session.
- `confirmed_slots`: occupied date/court/hour rows protected by a unique index.
- `session_participants`: expected players and their linked accounts when known.
- `check_ins`: accepted or rejected attempts with server receipt time and location result.
- `warnings`: pending, explained, confirmed, or dismissed attendance/false-report warnings.
- `warning_explanations`: user explanations retained as an audit trail.
- `background_jobs`: durable OCR, thumbnail, metadata stripping, and attendance jobs.
- `audit_events`: administrator decisions and security-relevant state changes.

All timestamps are stored as timezone-aware values. The server receipt time, not a browser-supplied time, controls report and check-in timing.

## 8. Security and privacy rules

- Use only synthetic identities, permits, coordinates, and evidence in source control and demos.
- Store passwords only as BCrypt hashes combined with an environment pepper.
- Enforce role checks on every administrator endpoint.
- Validate upload size and media type; generate server-side filenames and block path traversal.
- Remove image metadata before processed evidence is served.
- Never expose permit numbers, emails, photo paths, OCR diagnostics, or exact location to the public grid.
- Use secure cookie settings in production configuration and protect state-changing requests from CSRF.
- Record administrator decisions in an audit trail.

## 9. Delivery phases

### Phase 1: runnable foundation

- Maven Wrapper and Spring Boot skeleton.
- Configuration validation and local setup instructions.
- Flyway schema and JDBC repository foundation.
- Registration, login, logout, and role authorization.
- Administrator schedule publication.
- Public six-court schedule grid.

### Phase 2: report confirmation core

- Report form, participant rules, camera/location inputs, and evidence storage.
- Bounded worker pool and durable jobs.
- OCR interface and deterministic demo implementation.
- Transactional singles/doubles confirmation and conflict retention.
- Administrator review queue and whole-sheet transcription.

### Phase 3: attendance and real-time behavior

- Participant check-in and time/location rules.
- Scheduled warning generation, explanations, and administrator decisions.
- SSE schedule updates and reconnect behavior.

### Phase 4: verification and presentation

- Unit, repository, integration, security, upload, and 50-client concurrency tests.
- Synthetic demo-data seed profile.
- Accessibility and mobile-layout pass.
- Reproducible README, architecture diagram, five-minute demo script, and grading evidence matrix.

## 10. Full-credit quality checklist

### Direct evidence for course requirements

- [ ] At least three advanced concepts are visible in working code and the live demo.
- [ ] Concurrency is enforced by PostgreSQL, not only by an in-memory Java check.
- [ ] A two-slot doubles operation proves transactional all-or-nothing behavior.
- [ ] The application is clearly more than CRUD: validation rules, evidence pipeline, live push, jobs, and conflict resolution all run.
- [ ] The project builds and starts from documented commands on a clean machine.

### Engineering quality

- [ ] Controllers are thin; domain rules live in testable services.
- [ ] JDBC resources are always closed and statements are parameterized.
- [ ] Errors return useful HTTP statuses without leaking stack traces or secrets.
- [ ] Logs contain correlation IDs and useful job/report identifiers.
- [ ] No secret, `.env`, real personal data, build output, or evidence file is committed.
- [ ] Important decisions and non-obvious invariants have concise comments.

### Test evidence

- [ ] Registration uniqueness and authorization tests pass.
- [ ] Time, location, singles, doubles, and one-session-per-day rule tests pass.
- [ ] Upload validation and path-safety tests pass.
- [ ] Fifty simultaneous claims for one slot produce exactly one confirmed slot.
- [ ] A doubles conflict leaves zero partially claimed slots.
- [ ] Duplicate/retried jobs and check-ins do not create duplicate effects.
- [ ] SSE update and disconnect behavior is covered.

### Presentation readiness

- [ ] Demo data can be reset with one documented command.
- [ ] The five-minute path demonstrates user, administrator, conflict, live update, and warning behavior.
- [ ] Slides name each advanced Java concept and point to the visible behavior that proves it.
- [ ] A fallback recording or screenshots exist in case classroom networking fails.
- [ ] Known limitations are stated accurately rather than hidden.

## 11. Definition of done

The project is complete only when the build is green, the application can be started from the README, all critical flows work with synthetic data, concurrency invariants are verified against PostgreSQL, the repository contains no private data, and the presentation package directly maps the implementation to the instructor's requirements.
