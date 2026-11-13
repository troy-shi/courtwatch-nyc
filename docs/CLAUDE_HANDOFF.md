# Claude Implementation Handoff

## Starting point

Continue from branch `feature/first-working-version`.

The repository currently contains:

- a Spring Boot 4.1.2 / Java 17 Maven project with Maven Wrapper;
- the proposed PostgreSQL schema in `V1__initial_schema.sql`;
- configuration properties and environment-variable placeholders;
- account JDBC repository, registration service, BCrypt-plus-pepper password encoder;
- Spring Security configuration and optional administrator bootstrap;
- the reviewed architecture and acceptance checklist in `IMPLEMENTATION_PLAN.md`.

The current source compiles with:

```bash
./mvnw -DskipTests compile
```

It is a foundation, not a complete application. Do not describe unfinished flows as implemented.

## Non-negotiable architecture rules

1. Use plain JDBC repositories and explicit transaction boundaries. Do not introduce JPA/Hibernate.
2. A submitted report is append-only evidence. It must not directly overwrite a confirmed slot.
3. PostgreSQL constraints are the final concurrency authority; do not rely on an in-memory lock.
4. Confirming doubles must insert both hourly slots in one transaction. A conflict on either slot rolls back everything.
5. Store every accepted report. A losing report becomes `CONFLICT`; it is not deleted.
6. Persist background jobs in the same transaction as the business change that creates them.
7. Workers claim durable jobs using row locking such as `FOR UPDATE SKIP LOCKED`.
8. The bounded Java executor controls resource use, but the database job table prevents work loss after restart.
9. OCR is behind an interface and never bypasses location, time, identity, or slot-conflict validation.
10. Use server receipt time for reports and check-ins. Inject `Clock` into time-sensitive services.
11. Warning generation creates pending warnings only. An administrator must confirm a warning before it counts.
12. Publish SSE updates only after a successful transaction commit.
13. Use only synthetic names, permits, locations, and evidence in tests and demo data.

## Implementation order

### Phase 1: runnable foundation

- Add API error handling with safe JSON responses.
- Complete registration, authentication status, logout support, and authorization tests.
- Implement administrator schedule publication.
- Implement the public 6-court, 7 a.m.-8 p.m. grid.
- Build accessible, mobile-friendly static pages for registration, login, the public grid, and administrator publication.
- Add local PostgreSQL setup instructions and a deterministic demo-data profile.

### Phase 2: report and confirmation pipeline

- Add report submission, participant validation, geofence validation, and safe evidence storage.
- Add a durable background-job repository and bounded `ThreadPoolExecutor`.
- Define `OcrEngine` and provide a deterministic demo implementation before optional Tesseract integration.
- Implement administrator review and whole-sheet transcription.
- Implement transactional singles/doubles confirmation and conflict retention.

### Phase 3: attendance and real-time behavior

- Implement time-window/location check-in with idempotency.
- Add scheduled attendance evaluation and pending warnings.
- Add user explanations and administrator warning decisions.
- Add an SSE registry, reconnect behavior, and after-commit notifications.

### Phase 4: proof and presentation

- Add PostgreSQL integration tests, including two separate 50-client tests:
  - all 50 concurrent report submissions are retained;
  - exactly one of 50 concurrent confirmations for the same slot succeeds.
- Add a doubles rollback test proving no partial first slot remains.
- Test duplicate check-ins, time boundaries, job retry/restart recovery, upload validation, and authorization.
- Finish README setup/run/reset commands, synthetic demo data, and a five-minute demo script.

## Required code structure

Keep controllers thin and organize code by feature. A recommended package structure is:

```text
account/
schedule/
report/
confirmation/
evidence/
job/
attendance/
warning/
sse/
admin/
config/
web/
```

Each feature should normally have request/response DTOs, a service containing business rules, and a JDBC repository containing SQL. Avoid a generic CRUD service layer.

## Concurrency-test pattern

Use 50 independent tasks, a ready latch, and one start latch so the database operations begin together. Each confirmation call must cross a Spring transactional proxy and obtain its own transaction/connection.

After the test, assert:

```text
reports stored          = 50
confirmed reports       = 1
confirmed occupied slot = 1
conflict reports        = 49
lost reports            = 0
```

Do not weaken the assertion to merely checking that the HTTP requests returned.

## Completion rule

After every phase, run the relevant tests and update `README.md` truthfully. Do not move to optional OCR improvements until PostgreSQL concurrency and transaction tests pass. Before final delivery, compare the implementation against every checkbox in `IMPLEMENTATION_PLAN.md`.
