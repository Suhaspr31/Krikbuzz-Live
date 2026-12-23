# Software Requirements Specification

**Project:** Krikbuzz Live · **Baseline:** KL-001 · **Status:** proposed, unimplemented · **Target:** 26 December 2026

## 1. Purpose and scope

Specify a mobile-first cricket match centre with live scoring, ordered reconnect, over predictions, chat, and database-grounded AI. The MVP is one continuously simulated match (`demo`), fan/admin accounts, one backend deployment and PostgreSQL. Optional features include multiple simultaneous matches, real scoring-provider ingestion, social features, rich player analytics, push notifications, and advanced model personalization; none is required for MVP.

## 2. Stakeholders and assumptions

Fans follow a match, chat, ask questions, predict an upcoming over, and view standings. Admins can request simulation actions. Operators configure secrets and database connections. Assume one authoritative PostgreSQL database and initially one application instance; a public free-tier host may sleep or restart. External AI is optional at runtime and can fail or be quota-limited. Exact tournament rules, innings transitions, overs per innings, and administrator provisioning remain product decisions. Passwords are hashed; tokens and provider secrets are never stored in source control.

## 3. Functional requirements

| ID | Requirement |
|---|---|
| M1 | Users can sign up and log in; successful responses return bearer token and user. Fan/admin roles are checked server-side. |
| M2 | Every delivery is persisted with an increasing per-match sequence. Scoring handles legal deliveries, wides, no-balls, wickets, runs, overs and run rate. |
| M3 | WebSocket fans out to 50 connected clients within one second under the defined test profile. Reconnect supplies a sequence and receives every later committed ball in order, without gaps or duplicates, before live delivery. |
| M4 | A fan submits one prediction for each innings/over, from `0-5`, `6-10`, `11+`, before that over begins. Correct bucket earns 10 points, adjacent bucket 3, otherwise 0; leaderboard is updated idempotently. |
| M5 | Match chat allows at most five messages per rolling ten seconds per user. AI moderation rejects abusive content with HTTP 422. |
| M6 | Commentary is generated asynchronously for each delivery. Ask-the-Match answers use only stored facts, avoid invented numeric statistics, and refuse unsupported questions. |
| M7 | Frontend is responsive, mobile-first, keyboard-operable and accessible, with loading, empty and error states. |
| M8 | `demo` continuously simulates at least one ball every three seconds and loops automatically. A single active simulator per match is enforced. |

### M4 implementation policy

KL-007 implements M4 with the original run-bucket contract: `0-5`, `6-10`, and `11+`; exact earns 10, adjacent earns 3, and other predictions earn 0. Submission closes at the first committed delivery in the target over. Persisted `delivery_record.total_runs` (including extras) determines the actual bucket, and six legal balls—not six delivery rows—complete a normal over. A started partial final over settles if an innings ends early; future overs that never began are VOID with no award.

## 4. Quality attributes / acceptance targets

- **Ordering/durability:** sequence allocation and delivery insert commit atomically; only committed rows are published. Replay/live handoff has no missing or duplicate sequence in concurrency tests.
- **Realtime:** for 50 clients on the documented test environment, committed delivery reaches each connected client within 1 second at the agreed percentile (default p95); report p50/p95/p99 and errors. This is a test target, not a hosting guarantee.
- **Security:** BCrypt/Argon2 password hashing; short-lived signed access JWT; strict server authorization; input validation; secrets from environment; no tokens/passwords in logs.
- **Resilience:** bounded AI queues/timeouts, provider failure isolation, persistent delivery recovery, structured errors, health checks and useful logs.
- **Usability:** responsive layouts, semantic controls, visible focus, adequate contrast, reduced-motion consideration, and announced live updates without overwhelming screen readers.
- **Maintainability:** modular package boundaries, versioned SQL migrations, configuration externalized, automated unit/integration/contract tests.

## 5. Constraints

Spring Boot, Spring Security, Spring WebSocket, Maven; React/TypeScript/Vite/Tailwind; PostgreSQL; modular monolith; Windows development and Docker. Use Maven Wrapper because global Maven is absent. Select a Spring Boot-supported JDK/toolchain in KL-002; do not install software during KL-001. Zero additional budget and public free-tier operation are required; uninterrupted 24/7 service and unlimited AI usage cannot be promised.

## 6. Out of scope and risks

No implementation is included in KL-001. External live score feeds, paid infrastructure, guaranteed always-on hosting, and broad cricket rule variations are out of MVP. Main risks: ambiguous scorecard semantics, free-tier suspension/quotas, AI moderation false decisions, race conditions in replay and prediction lock, and simulated cycle boundaries. Resolve decisions in the implementation backlog before coding affected behavior.
