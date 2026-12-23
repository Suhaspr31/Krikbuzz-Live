# Requirements Traceability

This maps requirements to implemented components and verification. KL-006 implements replay-safe, bounded WebSocket event delivery. Prediction logic, chat and AI remain unimplemented.

## KL-002 completion evidence

| Item | Implemented artifact | Verification status |
|---|---|---|
| Foundation | `backend/pom.xml`, Maven wrapper scripts, React/Vite/TypeScript app, Tailwind Vite integration | Build checks must be reported from actual local execution. |
| Health API | `HealthController` at `GET /api/health`, exact `{"status":"ok"}` body, public security rule | Automated MockMvc contract test added. |
| Local database | PostgreSQL 17 Compose service, localhost-only binding, persistent named volume and health check; Flyway dependency/config present | Docker startup must be reported only if Docker can run. No cricket schema is included. |
| Frontend shell | responsive project header, API status, loading/unavailable/placeholder states and typed health client | Typecheck and production build added to CI. |
| CI/config/docs | `.github/workflows/ci.yml`, environment example, ignore rules, README local setup | CI workflow created; not remotely executed in KL-002. |

No M1–M8 domain requirement is claimed complete. Health API is a KL-002 foundation item, not a substitute for match functionality.

## KL-003 completion evidence

| Item | Artifact | Verification status |
|---|---|---|
| Relational schema | Flyway V1: users, teams/players, match/cycle/innings, delivery, outbox, prediction/award, chat and commentary | Added; migration/schema validation requires Docker and was skipped here. |
| Domain mappings | JPA entities, enums, bucket converter, repositories | Sources compile; Hibernate validation is in Testcontainers context but skipped without Docker. |
| Sequence and atomic persistence seam | Pessimistic row-lock allocator and transactional delivery/innings/outbox service | Tests added for concurrency, rollback and cycle continuity; integration tests skipped without Docker. |
| Health/security | Existing health contract plus protected-path test | 2 health/security tests passed. |

No authentication workflow, scoring engine, prediction scoring, chat moderation, commentary generation, simulator or WebSocket broadcaster is claimed implemented.

## KL-004 completion evidence

| Item | Artifact | Verification status |
|---|---|---|
| Signup/login | `AuthController`, validated DTOs, service and public response DTO | Added; database integration tests await Docker. |
| Password/email | BCrypt strength 12, normalized email, unique DB constraint and race-safe conflict mapping | Tests added; not run without PostgreSQL Testcontainer. |
| JWT/security | Nimbus Resource Server, HS256 key from required environment variable, issuer/audience/time validation, stateless chain | Compiles; database-backed integration tests await Docker. |
| Roles | Signup creates FAN only; current authority loaded from DB; simulate matcher requires ADMIN; optional bootstrap | Tests added; skipped without Docker. |
| Health | Exact public health contract and protected-path `401` | 2 tests passed in `mvnw clean verify`. |

## KL-006 realtime evidence

| Requirement | Artifact | Verification status |
|---|---|---|
| M3 ordered catch-up/live events | `MatchWebSocketHandler`, `WebSocketReplayService`, `RealtimeClient`, delivery-ledger bounded replay | Unit merge/gap/slow-client tests and PostgreSQL embedded-server test added; run results must be recorded from Docker-enabled `clean verify`. |
| M3 committed outbox fan-out | `OutboxDispatcher`, `OutboxDispatchService`, full ball payload in transactional outbox | Rollback, fan-out, and outbox-recovery integration checks added; database verification depends on Docker. |
| M3 security/resource bounds | handshake validation, exact origin allowlist, no URL credentials, inbound policy close, bounded queues/executors/session cap | Handshake contract tests added; database/server integration must be run. |
| 50 spectators / p95 target | `tools/websocket-load-test.mjs` | Reproducible 50-client tool added. No execution or latency claim recorded yet. |

## KL-007 prediction evidence

| Requirement | Artifact | Verification status |
|---|---|---|
| M4 bucket prediction and SRS points | `PredictionBucket`, `PredictionService`, `PredictionController` | SRS policy implemented: exact 10, adjacent 3, other 0. PostgreSQL/MockMvc cases added; run status is in the completion report. |
| Close before first delivery | shared `CricketMatchRepository.findByIdForUpdate` lock in submit and scoring; delivery-ledger existence check | Submit-vs-first-ball PostgreSQL race test added. |
| Exact persisted scoring, partial innings and void overs | `PredictionSettlementService` using `delivery_record.total_runs` and legal-delivery count | Extras, illegal-ball boundary, early innings, and never-started overs integration cases added. |
| Idempotent durable points and recovery | V3 prediction state; existing unique `prediction_award`; startup reconciliation | retry, concurrent settlement, rollback, and restart reconciliation cases added. |
| Private predictions and deterministic leaderboard | `/predictions/me`, paged `/leaderboard`, `/leaderboard/me`; JWT subject authorization | ownership, role, pagination, accuracy, and tie-order integration cases added. |
| Realtime prediction notifications | existing KL-006 ball contract | Deferred: REST remains authoritative to preserve strictly increasing delivery event sequence and avoid exposing private prediction data. |

| Requirement | Planned components | Verification |
|---|---|---|
| M1 auth and roles | identity module, JWT filter/service, security policies | unit password/token tests; integration signup/login; contract 401/403; admin endpoint role tests |
| M2 durable sequence/scoring | ScoringService, ScoreCalculator, match/delivery/outbox repositories | scoring unit matrix; PostgreSQL transaction integration; concurrent sequence allocation; rollback leaves no gap; extras/legal-ball cases |
| M3 realtime/reconnect | ReplayService, WebSocket handler, outbox relay | replay/live race integration; client dedupe/gap tests; 50-client load with latency and loss metrics; relay crash recovery |
| M4 predictions | PredictionService, settlement, award and leaderboard queries | boundary bucket tests; lock-vs-first-delivery race; duplicate submit; exactly-once settlement; leaderboard integration |
| M5 chat | ChatService, limiter, ModerationPort | rolling-window concurrency test; provider moderation contract; fail-safe policy test; abusive 422 API contract |
| M6 commentary and questions | async executor, provider adapter, verified facts query | bounded queue/timeout tests; failure does not block scoring; grounding tests with numeric fact allowlist and unsupported-question refusal |
| M7 frontend quality | React pages/components and accessibility patterns | responsive viewport checks; keyboard/screen-reader review; loading/empty/error component tests; browser journey tests |
| M8 demo simulator | lease service, scheduled tick, cycle state | fake-clock schedule tests; multi-worker lease test; restart/cycle reset integration; sequence remains monotonic |

Cross-cutting: migration from empty database; configuration/secret checks; API schema compatibility; structured errors; logs without credentials; dependency vulnerability review; deployment smoke test. Requirement owner should define exact p95 machine/profile and supported innings rules before release acceptance.
