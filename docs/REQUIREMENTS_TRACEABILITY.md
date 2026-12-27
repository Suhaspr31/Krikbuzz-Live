# Requirements Traceability

This file retains milestone traceability. For the current submission status, see the M1–M7 matrix in the README. Older milestone rows describe what was added at that point; the KL-020 reconciliation below supersedes stale test counts and feature-status statements.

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

The initial foundation did not include auth, scoring, prediction, moderation, commentary, simulator, or WebSocket workflows; completed milestone evidence follows below.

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

## KL-008 chat evidence

| Requirement | Artifact | Verification status |
|---|---|---|
| Match chat persistence and server identity | V1 `chat_message`, `ChatService`, JWT subject, explicit `ChatMessageDto` | PostgreSQL/MockMvc tests added for FAN/ADMIN send, ignored spoof fields and row reload; execution requires Docker. |
| Safe content and moderation | `ChatModerationService`, deterministic checks, optional safeguard-model adapter | Deterministic checks precede optional AI moderation. A valid AI rejection maps to 422; invalid/unavailable mandatory AI moderation fails closed with 503 before persistence. Operator-reported live Groq 400/503 remains unresolved; see README M5 status. |
| Abuse control | bounded `ChatRateLimiter` | Unit rolling-window, `Retry-After` and expiry/cap tests; PostgreSQL/API limit case added. Limiting is per application instance. |
| REST history | `/api/matches/{id}/chat?limit&before` | Exclusive cursor, deterministic order and cross-match tests added. |
| Chat live and catch-up | V4 `chat_seq`, `chat_match_cursor`, `/ws/chat`, after-commit dispatcher | Embedded-server tests cover clients, rollback, reconnect, origin, cursor checks and concurrent sequence allocation; requires Docker. |
| Keep ball protocol separate | dedicated chat handler and match-local cursor | Existing `/ws` protocol and tests remain unchanged; full Docker-enabled suite is required for confirmation. |

## KL-009 AI evidence

| Requirement | Artifact | Verification status |
|---|---|---|
| Provider integration | `AiProvider`, `SpringAiGoogleProvider`, Spring AI `ChatClient` | Optional Google GenAI adapter; no-key mode selected by default; automated provider calls are stubbed. |
| Grounded Ask | `MatchContextBuilder`, `DeterministicMatchAnswers`, authenticated `/api/matches/{id}/ask` | deterministic score/over answers, unsupported fact fallback, numeric output checks and per-user limit covered by unit/integration tests. |
| Delivery commentary | after-commit `DeliveryCommittedEvent`, bounded coordinator, V1 `ai_commentary` | fallback persistence and duplicate trigger covered by PostgreSQL integration test; recovery scan is implemented. |
| M5 AI moderation | `ChatModerationService`, `GroqProvider`, feature-specific AI budget | Provider-mocked tests cover valid allow/reject and unavailable/invalid responses. Operator-reported live Groq safeguard HTTP 400 and resulting 503 remain unverified against the current deployment; do not claim full live compliance. |

## KL-010 frontend evidence

| Requirement | Artifact | Verification status |
|---|---|---|
| Match centre and realtime | `MatchWorkspace`, `useBallFeed`, typed API client and `/ws` | User-reported Windows frontend suite, typecheck, lint, build, and Playwright run passed; public backend/browser availability remains unverified in the KL-020 network-restricted audit. |
| Auth and protected actions | in-memory JWT session, login/signup dialog, FAN/ADMIN-aware controls | request contracts align to backend; no token persistence or URL use |
| Predictions, leaderboard, chat, AI | match tabs backed by prediction, leaderboard, chat, commentary and Ask APIs | real requests implemented; provider remains server-side; PostgreSQL-backed E2E requires local services |
| Responsive/accessibility | custom responsive styles, keyboard controls, labels, reduced motion, selective live announcements | static build verified; 360/390/768/1024/1440 browser review remains outstanding |

## KL-011A and KL-020 reconciled QA evidence

| Requirement | Evidence | Status |
|---|---|---|
| Backend/API/database/realtime regression | Latest reported Docker-enabled Windows run for the current code: Maven `clean verify`, 138 tests passed, 0 failures, 0 errors, 0 skipped | PASS (reported run; not rerun as part of this documentation-only change) |
| Frontend compile/build and protocol behavior | User-reported Windows typecheck/build; 10 Vitest component tests and 9 Node protocol tests passed | PASS (reported) |
| Real ESLint | User-reported Windows `npm run lint` passes | PASS (reported) |
| Browser E2E and automated accessibility | User-reported Chromium Playwright 2/2; axe reported zero violations. Manual screen-reader review remains open. | PASS (reported automated; manual review pending) |
| Simulator cadence and rollover | Prior focused Docker-backed scheduled cadence and `SimulatorLeaseIntegrationTest` rollover evidence passed; current full suite is reported as 138/138 | PASS (prior focused evidence and latest suite report) |
| Gitleaks | Prior full reachable-history scan reported zero findings across 27 commits after application changes; rerun for KL-020 documentation changes | Pending KL-020 validation |

Detailed evidence and release gate are in `E2E_ACCEPTANCE_MATRIX.md`.

| Requirement | Planned components | Verification |
|---|---|---|
| M1 auth and roles | identity module, JWT filter/service, security policies | unit password/token tests; integration signup/login; contract 401/403; admin endpoint role tests |
| M2 durable sequence/scoring | ScoringService, ScoreCalculator, match/delivery/outbox repositories | scoring unit matrix; PostgreSQL transaction integration; concurrent sequence allocation; rollback leaves no gap; extras/legal-ball cases |
| M3 realtime/reconnect | ReplayService, WebSocket handler, outbox relay | replay/live race integration; client dedupe/gap tests; 50-client load with latency and loss metrics; relay crash recovery |
| M4 predictions | PredictionService, settlement, award and leaderboard queries | boundary bucket tests; lock-vs-first-delivery race; duplicate submit; exactly-once settlement; leaderboard integration |
| M5 chat | ChatService, limiter, deterministic moderation baseline, chat cursor and WebSocket | rolling-window test; provider-free 422 contract; rollback, replay and cursor-ordering tests. Semantic AI moderation remains outstanding. |
| M6 commentary and questions | async executor, provider adapter, verified facts query | bounded queue/timeout tests; failure does not block scoring; grounding tests with numeric fact allowlist and unsupported-question refusal |
| M7 frontend quality | React pages/components and accessibility patterns | responsive viewport checks; keyboard/screen-reader review; loading/empty/error component tests; browser journey tests |
| M8 demo simulator | lease service, scheduled tick, cycle state | fake-clock schedule tests; multi-worker lease test; restart/cycle reset integration; sequence remains monotonic |

Cross-cutting: migration from empty database; configuration/secret checks; API schema compatibility; structured errors; logs without credentials; dependency vulnerability review; deployment smoke test. Requirement owner should define exact p95 machine/profile and supported innings rules before release acceptance.
