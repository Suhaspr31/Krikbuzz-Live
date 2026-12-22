# Test Strategy

KL-002 adds Spring context and health contract tests. Execution is environment-dependent; consult the KL-002 completion report before treating tests as passing. Later tests should use deterministic clocks, seeded data, provider fakes and PostgreSQL integration containers where Docker is available. Unit tests should not require external AI calls.

## Layers

- **Unit:** cricket score calculator (wides, no-balls, byes, wickets, legal balls, over/run rate); bucket and points logic; DTO validation; auth rules; simulator state/cycle; replay ordering and dedupe.
- **Integration:** real PostgreSQL migrations, transaction rollback, lock behavior, uniqueness, outbox recovery, repository queries, HTTP security and WebSocket handler with embedded server.
- **Contract:** endpoint paths and JSON shapes in `API_CONTRACT.md`; status codes (including 422 and 429); generated client compatibility; WebSocket event shape and sequence type.
- **Concurrency:** parallel score submissions produce unique contiguous committed sequences; prediction submit races first ball; duplicate relay is harmless; single simulator lease; chat window limits; simultaneous prediction settlement yields one award.
- **AI safety:** tests use stubbed providers. Assert question prompts receive only database facts; fabricated unsupported numbers are refused; provider output numbers are checked against supplied evidence or stripped/refused; prompt injection cannot expand the fact set. Test timeout, quota error, malformed output, empty response and moderation uncertainty. Do not treat model self-report as proof.
- **Load/realtime:** 50 authenticated clients, sustained simulated deliveries, reconnect churn and concurrent replay/live handoffs. Measure event commit-to-client latency p50/p95/p99, delivery count, sequence gaps, duplicates, disconnects, CPU/memory and DB pool saturation. Acceptance target: p95 <= 1s in stated test environment; zero missing committed events; duplicates may arrive at transport level but clients apply each once.
- **Frontend/accessibility:** responsive widths, keyboard-only flows, focus visibility, semantics, contrast, reduced motion, loading/empty/error states and assistive technology spot checks.

## Failure and recovery scenarios

Kill process after delivery commit before relay; after relay send before mark; during replay handoff; exhaust bounded AI queue; make DB unavailable; restart simulator around cycle boundary; expire lease while old owner is paused. Verify durable recovery and explicit errors without score corruption. Separate liveness from readiness probes.

## Release gates

All migrations apply from clean DB; critical scoring, auth, replay, prediction and moderation tests pass; static checks/build pass; load profile and environment are recorded; no secrets in artifacts; deployment smoke check. No test result should be reported as passing until actually run.
