# Implementation Plan (KL-002 onward)

Deadline: 26 December 2026. Sequence is dependency-ordered; reserve final days for integration and demo hardening. Dates are planning guidance, not commitments. Every stage requires review before claiming functionality.

| ID | Work | Depends on | Exit evidence |
|---|---|---|---|
| KL-002 | Confirm innings/extras/prediction semantics and JDK/Spring Boot compatibility; create Maven Wrapper build, React/Vite TypeScript shell, local Docker PostgreSQL, env example, health endpoint and CI/build checks. | KL-001 | Foundation implemented; actual acceptance evidence recorded in completion report. |
| KL-003 | Establish migration framework, initial schema, common errors/config/logging, repository integration test setup. | KL-002 | Clean DB migration and rollback/constraint integration checks. |
| KL-004 | Signup/login, password hashing, JWT and server role authorization. | KL-003 | Auth contract/security tests pass; admin role cannot be self-selected. |
| KL-005 | Match read models, scoring rules, transactional sequence/delivery/outbox persistence, REST history, and leased demo simulator with innings/cycle progression. | KL-003 | Scoring unit matrix plus PostgreSQL REST/persistence tests; persisted score agrees with delivery ledger; one delivery per <=3 sec under local profile. |
| KL-006 | Native WebSocket fan-out, ordered outbox polling, bounded client queues, and gap-free delivery-ledger replay/reconnect. | KL-005 | PostgreSQL handshake/replay/rollback/live tests, deterministic merge and slow-client tests, plus a reproducible 50-client profile; report measurements only after running it. |
| KL-007 | Immutable over-bucket predictions, atomic lock versus first delivery, durable settlement, points and leaderboard. | KL-004–KL-006 | SRS M4 contract, PostgreSQL race/idempotency/recovery tests and deterministic leaderboard verified. |
| KL-008 | Match chat REST/history, deterministic moderation and rate limiting, dedicated replay-safe chat WebSocket. | KL-004, KL-003, KL-006 | PostgreSQL migration/cursor tests, auth/moderation/rate-limit coverage, rollback and reconnect tests; multi-instance delivery remains unsupported. |
| KL-009 | Optional Spring AI provider integration, grounded Ask the Match, async persisted commentary and deterministic no-key fallback. Semantic AI moderation deferred. | KL-008 | Provider outage/fail-safe tests, budget and privacy review; no provider is required for baseline operation. |
| KL-010 | Complete React frontend and integrate existing match, auth, realtime, prediction, chat and AI APIs. | KL-004–KL-009 | Typecheck/build, frontend protocol tests, Docker-backed backend verification and browser smoke test. |
| KL-011A | End-to-end integration, reliability and security QA; no deployment work. | KL-002–010 | Backend/frontend checks, browser journeys where tooling permits, simulator measurements, security review and evidence matrix. |
| KL-012 | End-to-end integration, 50-client latency/load profile, threat review, deployment candidate and demo rehearsal. | KL-002–011 | Recorded results, known limits, no unresolved critical defects. |

## Critical path and scope control

Protect schema/scoring/replay and end-to-end demo first. Optional work only after all required features are integrated: multiple matches, live external score ingestion, richer player stats, push notifications, social profiles, advanced AI personalization. Cut optional work before compromising sequence correctness, auth, prediction idempotency, grounding, accessibility, or end-to-end verification. Keep one source of truth in PostgreSQL and avoid microservices.

## KL-011A verification status — 24 December 2026

User-reported Windows frontend QA passed: real ESLint, typecheck, production build, Vitest 8/8, Node protocol tests 9/9, Playwright Chromium 2/2, and browser axe with zero violations. Updated backend code has 92 tests; the latest Codex run passed 34 and skipped 58 because Docker was inaccessible. The Docker-enabled Windows rerun is pending, and the expanded GitHub Actions workflow has not yet been run. KL-011A remains below its release gate until updated backend verification completes with zero skips and CI passes. See [E2E acceptance matrix](E2E_ACCEPTANCE_MATRIX.md). No deployment or release-candidate activity was performed.

## Immediate decisions

Confirm supported overs/innings and tie/boundary behavior; precise over-run bucket calculation including extras; moderation fail-safe UX; JWT lifetime and WebSocket credential strategy; deployment host and database retention; load-test percentile/environment. Resolve these before their dependent implementation stages.
