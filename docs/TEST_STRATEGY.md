# Test Strategy

KL-002 adds health/security contract tests; KL-003 adds PostgreSQL 17 Testcontainers integration tests. PostgreSQL tests require Docker and use an ephemeral container, never the developer's persistent Compose volume. Without Docker, Testcontainers marks database tests skipped; it does not claim migration or database behavior passed. Unit tests should not require external AI calls.

KL-004 auth integration tests cover signup/hash/role response, duplicate and invalid inputs, login and generic credential failures, JWT claims/expiry/tampering, protected requests and FAN versus ADMIN simulation authorization. They use a disposable PostgreSQL 17 Testcontainer.

## Layers

- **Unit:** cricket score calculator (wides, no-balls, byes, wickets, legal balls, over/run rate); bucket and points logic; DTO validation; auth rules; simulator state/cycle; replay ordering and dedupe.
- **Integration:** real PostgreSQL migrations, transaction rollback, lock behavior, uniqueness, outbox recovery, repository queries, HTTP security and WebSocket handler with embedded server.
- **Scheduling isolation:** the ordinary test application config disables demo and outbox scheduling. Dedicated simulator/realtime contexts enable only the scheduler under test and dirty the context after the class so executor shutdown precedes Testcontainers teardown.
- **KL-003 database integration:** clean Flyway migration plus Hibernate validation; duplicate normalized email/prediction rejection; parallel sequence allocation; delivery/outbox rollback; outbox consistency; sequence continuity over multiple cycles.
- **Contract:** endpoint paths and JSON shapes in `API_CONTRACT.md`; status codes (including 422 and 429); generated client compatibility; WebSocket event shape and sequence type.
- **Concurrency:** parallel score submissions produce unique contiguous committed sequences; prediction submit races first ball; duplicate relay is harmless; single simulator lease; concurrent chat senders serialize on the chat cursor; chat window limits; simultaneous prediction settlement yields one award.
- **KL-007 prediction:** real PostgreSQL tests cover authenticated FAN submission, validation/404/409 responses, current cycle/innings targeting, duplicate uniqueness, submit-versus-first-delivery serialization, concurrent submissions, bucket scoring, extras, legal-ball completion, partial final innings, VOID predictions for overs never started, concurrent/retried settlement, transaction rollback, startup reconciliation, leaderboard pagination/ties/accuracy and caller-only prediction reads. V3 is forward-only and tests apply Flyway from an empty database.
- **KL-008 chat unit:** Unicode/whitespace normalization, malformed/control input, blocked terms, link and duplicate-message moderation, five-per-ten-second retry timing, limiter expiration/bounds, replay merge/gap detection and slow-client isolation.
- **KL-008 chat integration:** PostgreSQL Testcontainers and embedded Tomcat cover V4 migration, JWT sender identity/roles, 400/404/422/429 contracts, accepted persistence, deterministic cursor pages and match isolation, rollback/publication boundary, concurrent contiguous chat sequences, two-client fan-out, reconnect replay and handshake origin/query restrictions. These tests require Docker.
- **KL-006 realtime:** PostgreSQL-backed handshake validation, exclusive catch-up, live fan-out, reconnect replay, rollback isolation, session cleanup, outbox poll error visibility, strict sequence merge, and bounded slow-client closure. Run `node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 50 --seconds 10` for the 50-spectator profile. It reports gaps, duplicates, reconnect coverage, and p50/p95 delivery-row-created-at-to-receipt estimates; this timestamp precedes DB commit and is not exact commit-to-client latency. No load result is claimed until run.
- **AI safety:** tests use stubbed providers. Assert question prompts receive only database facts; fabricated unsupported numbers are refused; provider output numbers are checked against supplied evidence or stripped/refused; prompt injection cannot expand the fact set. Test timeout, quota error, malformed output, empty response and moderation uncertainty. Do not treat model self-report as proof.
- **Load/realtime:** 50 authenticated clients, sustained simulated deliveries, reconnect churn and concurrent replay/live handoffs. Measure event commit-to-client latency p50/p95/p99, delivery count, sequence gaps, duplicates, disconnects, CPU/memory and DB pool saturation. Acceptance target: p95 <= 1s in stated test environment; zero missing committed events; duplicates may arrive at transport level but clients apply each once.
- **Frontend/accessibility:** responsive widths, keyboard-only flows, focus visibility, semantics, contrast, reduced motion, loading/empty/error states and assistive technology spot checks.

## Failure and recovery scenarios

Kill process after delivery commit before relay; after relay enqueue before mark; during replay handoff; exhaust a client queue; make DB unavailable; restart simulator around cycle boundary; expire lease while old owner is paused. Verify durable recovery and explicit close/reconnect behavior without score corruption. Separate liveness from readiness probes.

## Release gates

All migrations apply from clean DB; critical scoring, auth, replay, prediction and moderation tests pass; static checks/build pass; load profile and environment are recorded; no secrets in artifacts; deployment smoke check. No test result should be reported as passing until actually run.
