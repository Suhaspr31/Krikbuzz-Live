# Krikbuzz Live Architecture

## 1. System overview

Krikbuzz Live is a React client and Spring Boot modular monolith backed by PostgreSQL. The application simulates a demo cricket match; it does not ingest a real-world cricket feed. REST provides reads and authenticated writes. WebSocket transports committed ball and chat events. PostgreSQL remains the source of truth for match state and replay.

```mermaid
flowchart LR
  Browser[React 19 / TypeScript] -->|HTTPS REST| Controllers[Spring MVC controllers]
  Browser <-->|WSS /ws + replay cursor| MatchWS[Match WebSocket]
  Browser <-->|WSS /ws/chat + chat cursor| ChatWS[Chat WebSocket]
  Controllers --> Services[Domain services]
  Services <--> DB[(PostgreSQL)]
  Simulator[Scheduled demo simulator] --> Score[Scoring transaction]
  Score -->|delivery + match state + outbox| DB
  DB --> Poller[Ordered outbox poller]
  Poller --> MatchWS
  Score -. after-commit event .-> Async[Bounded commentary worker]
  Async --> Groq[Optional Groq HTTP adapter]
  Async --> Fallback[Deterministic commentary]
  Controllers --> ChatMod[Deterministic checks + optional AI moderation]
  ChatMod --> DB
  Controllers --> Ask[Snapshot-backed Ask]
  Ask -. optional grounded response .-> Groq
```

## 2. Components and responsibilities

- **Frontend:** `MatchWorkspace`, typed API client, `useBallFeed`, and `useChatStream` render the match, send authenticated actions, and reconnect with their last fully processed sequence.
- **Auth/config:** Spring Security resource-server validation, JWT issuer/audience/expiry checks, and roles loaded from persisted users.
- **Match/scoring:** `DemoSimulator`, `MatchScoringService`, cricket scoring engine, and `DeliveryPersistenceService` create committed delivery facts and update innings state.
- **Prediction:** `PredictionService`, `PredictionWindowService`, `PredictionSettlementService`, and leaderboard queries implement lock cutoff, one prediction per fan/target, durable awards, and reads.
- **Realtime:** match and chat WebSocket handlers, replay services, bounded client queues, and in-process registries.
- **Chat:** REST send and history, deterministic moderation, optional Groq moderation, a rolling per-user limiter, chat sequence cursor, and separate read-only chat WebSocket.
- **AI:** `MatchContextBuilder`, deterministic answer rules, provider adapters, response guards, per-feature/model budgets, and a bounded commentary worker.
- **Persistence:** Spring Data JPA/JDBC, Hibernate schema validation, and Flyway migrations V1–V4. Hibernate does not create or update the production schema.

## 3. PostgreSQL model

Migrations V1–V4 define the main persistence model:

- `app_user`: normalized unique email, password hash, server-assigned role.
- `team`, `player`, `match_cycle_player`: teams, roster identities, and batting slots.
- `cricket_match`, `match_cycle`, `innings_state`: match identity, cycle/innings progression, score, wickets, legal balls, and batter slots.
- `delivery_record`: immutable persisted delivery facts and match-local sequence, including batter runs, extras, legality, wicket, batter/bowler references, and creation timestamp.
- `match_event_outbox`: transactionally stored event payload and relay state.
- Prediction/award tables: immutable target over and bucket, settlement state, actual bucket, points, and unique award guard.
- `chat_message`, `chat_match_cursor`: durable chat text, sender projection, ordered cursor, and publication state.
- `ai_commentary`: one status/provenance row per delivery with pending/ready state and validated answer or deterministic fallback.

Foreign keys restrict deletion of delivery history. There is no automatic retention cleanup. Delivery, outbox, and commentary growth must be monitored before any archival/retention policy is introduced.

## 4. Simulator and scoring transaction

When enabled, `DemoSimulator` schedules one deterministic generated outcome for match `demo` at `DEMO_SIMULATOR_INTERVAL_MS` (default 3000 ms, range 100–3000 ms). It is not dependent on an open browser. It first checks the bootstrap state and acquires the database lease. A storage outage triggers bounded exponential retry; other unexpected runtime failures are surfaced.

The scoring service locks the match row, selects the active cycle and innings, applies the cricket scoring engine, and persists the delivery and aggregate update. A cycle contains two innings. After both innings complete, the next cycle is created. The sequence cursor is match-local and remains monotonic across cycles. Over number is zero-based in event/API data; physical delivery ordinal includes illegal deliveries while legal-ball count controls overs.

The scoring transaction includes the delivery row, match sequence/state changes, innings aggregate changes, and outbox event. Prediction settlement for the completed over (or partial final over) is part of the same transaction. No AI output is allowed to change score or scoring decisions.

## 5. Sequence allocation and outbox

`DeliveryPersistenceService.persist` obtains the match row with `findByIdForUpdate`, calls `allocateNextSequence`, inserts/flushed the delivery row, applies its aggregate update, inserts/flushed the outbox row, and raises an application event. The event listener for commentary runs after commit. The row lock serializes concurrent sequence allocation; database uniqueness is a final guard.

`OutboxDispatcher` polls pending rows in match/sequence order with bounded batches and `FOR UPDATE SKIP LOCKED`. `OutboxDispatchService` decodes the payload (or reconstructs older compact payloads from the durable delivery ledger), enqueues to the local session registry, then marks publication within its transaction. WebSocket network writes run on bounded send workers. If a relay crash causes duplicate enqueue, sequence deduplication handles overlap. If no spectators are connected, replay still uses the durable ledger, not `published_at`.

## 6. WebSocket broadcasting and resource bounds

`/ws` is a public read-only match stream. Origin and query parameters are validated at handshake. Each client has bounded replay/live buffers and an outbound queue; a shared bounded sender executor performs socket writes. The current registry rejects clients above its configured in-process session cap (100). Slow clients are closed with a retryable close status and should reconnect from their last processed cursor.

`/ws/chat` is a separate public read-only chat stream. Clients submit chat through authenticated REST, not through socket commands. Chat has its own cursor, replay logic, and sequencing; it does not reuse ball sequence numbers.

## 7. Reconnect, catch-up, and replay/live race

1. The browser bootstraps match state and a `latestSeq`, then connects with the last applied `since` cursor.
2. The match handler registers the client in replay-buffering mode before starting replay.
3. The replay service captures a committed high-water sequence, rejects a cursor ahead of it, and reads ledger pages through that fixed boundary.
4. Live events arriving during replay are buffered by sequence.
5. The client queues replay contiguously through the boundary, then drains buffered live events above it in order and switches to live mode.
6. Duplicate sequence values are ignored; a missing next sequence closes/resyncs rather than silently skipping data. The frontend can also catch up through `GET /api/matches/{id}/balls?since=...`.

The REST `createdAt` is the delivery row timestamp and is set before transaction commit. Measurements using it are record-creation-to-receipt, not precise commit-to-receipt latency.

## 8. Prediction cutoff and scoring

`GET /api/matches/{id}/prediction-window` reports the next unstarted over. The simulator never pauses for a prediction countdown. A fan can predict the following over while the current one is in progress. Prediction submit and scoring take the same match row lock; whichever commits first determines whether a prediction is accepted before that target over’s first delivery. `cycle` in a request is optional; when supplied, it must match the active cycle.

The bucket is based on total persisted team runs in the target over: `0-5`, `6-10`, `11+`. Exact earns 10 points, adjacent earns 3, and non-adjacent earns 0. Open predictions for overs that never start become void. Settlement and unique award insertion are transactional and reconciliation is idempotent. Leaderboard points sum durable awards; public read visibility is role-protected as implemented in SecurityConfiguration.

## 9. Authentication and authorization

Signup and login are public. Signup always creates a FAN; role cannot be selected in its request. Passwords are BCrypt hashes. JWT is stateless and validates signature, issuer, audience, and time claims. API routes use the JWT subject for user ownership. FAN/ADMIN checks are enforced server-side; admin bootstrap is disabled by default and requires explicit environment configuration.

Match summary, ball history, public chat history, prediction-window, and read-only WebSocket routes are public. Prediction submission and private prediction reads are FAN-only. Leaderboard routes require FAN or ADMIN. Chat sends and Ask require FAN or ADMIN. Simulation requires ADMIN. The match WebSocket does not accept bearer tokens in query parameters.

## 10. Chat moderation and rate limits

Chat text is normalized and validated, and sender identity is obtained from the authenticated JWT. A bounded in-memory rolling limiter allows at most five attempts per user in ten seconds per application process. Deterministic checks are always available. Optional semantic AI moderation is enabled with `AI_CHAT_MODERATION_ENABLED=true`; its strict JSON decision is validated before persistence. A valid rejection returns 422; if required AI moderation is unavailable, invalid, over quota, or times out, the request returns 503 and is not persisted/broadcast.

The rate limiter and provider budgets are process-local. They are not a distributed quota across multiple backend instances. Chat input is sent to the configured provider when AI moderation is enabled; operators should account for provider privacy terms and quota before enabling it.

## 11. Grounded Ask and AI providers

`MatchContextBuilder` reads match summary, latest persisted sequence, current cycle/innings aggregates, striker/non-striker roster slots, target when known, and ordered delivery facts under a read-only repeatable-read transaction. `DeterministicMatchAnswers` handles supported direct facts before provider use. The LLM receives the question plus snapshot facts, no tools or write access, and a response guard rejects unsupported numeric claims. Unknown player/venue/statistical facts are not filled from external knowledge.

`AI_PROVIDER=none` is the default deterministic no-key route. The optional Google GenAI integration uses Spring AI 2.1.1. Groq uses a separate direct OpenAI-compatible HTTP adapter behind the app `AiProvider` abstraction. Groq keys remain server-side. Provider 429 honors `Retry-After` with a bounded per-model cooldown; there is no automatic retry storm. Current local tests mock providers. The operator reported a live Groq safeguard 400 and commentary truncation; the exact 400 parameter is not known from the status-only production log, and the newer code has not been live verified.

## 12. Asynchronous commentary

After a delivery commits, the commentary coordinator writes/observes a durable `PENDING` row and submits work to a bounded single-worker queue. Queue saturation leaves the durable row pending for recovery rather than doing model work inline. The worker uses separate bounded provider execution, call budgets, and response guards. A valid response is persisted as AI source; provider failure, truncation, exhausted budget, or invalid output uses deterministic fallback. A startup scan recovers pending rows. The default commentary allowance is far below the 20 balls/minute simulator rate, so LLM text cannot be promised for every delivery under free quota.

## 13. Restart and database recovery

The simulator keeps state in PostgreSQL and uses UUID lease ownership with fencing/generation checks. After backend restart or cold start it resumes from committed match state and next sequence; it does not generate catch-up balls for sleep time. A transient storage failure enters bounded retry backoff. The outbox poller resumes pending event relay; socket clients reconnect and replay the missing persisted range. AI commentary recovery scans pending rows on startup.

Render Free may sleep during inactivity, so the simulator pauses and the first request may wait for cold start. These properties are implemented/tested locally but a production reboot, provider outage, or database restore drill has not been verified in this audit.

## 14. Horizontal scalability trade-offs

The current design is a single-instance MVP. Session registries, per-client buffers, chat rate limits, provider budgets, and outbox-to-socket delivery are in process memory. Two backend instances do not share connected-client registries or limiter state, and cannot claim all-node broadcast without a shared delivery mechanism. PostgreSQL row locks serialize scoring and same-match mutation.

There is no Redis, Kafka, managed pub/sub service, or distributed rate limiter configured. Multi-instance scale would require deliberate shared fan-out/cursor coordination, distributed quota and rate-limit semantics, replay/ownership testing, and operational monitoring—not just adding replicas.

## 15. Bottlenecks at 100,000 concurrent fans

100,000 concurrent fans are not a supported or measured capacity claim. The current application’s local WebSocket cap is 100 sessions, so 100,000 is beyond configured capacity before considering CPU or bandwidth. Beyond that explicit cap, likely bottlenecks include per-session memory/queues, network connection limits, send-worker saturation, single-node event fan-out cost, outbox polling, DB connection pool/row-lock contention, replay I/O, and persistent delivery/outbox/commentary growth. The available local 50-client benchmark does not establish this scale. Achieving it would require a redesigned multi-node fan-out, capacity/load testing, monitoring, and an approved hosting budget.

## 16. Security considerations

- JWT and DB credentials come from environment or deployment secret storage; `.env` is ignored. No API keys belong in browser configuration.
- Passwords are hashed; tokens are short-lived and validated for issuer/audience/time.
- CORS and WebSocket origins use explicit allowlists; no wildcard is the default.
- REST AI moderation fails closed when enabled and unavailable. Moderation prompts treat chat as untrusted data.
- Provider diagnostics include sanitized status/model/error identifiers and do not log prompts, chat text, authorization headers, or full response bodies.
- HTTPS/WSS termination and secret provisioning are deployment responsibilities; this audit did not verify live TLS or public network behavior.
- No application/database reset or production migration was part of this documentation task.

## 17. Deployment constraints

The intended deployment is Cloudflare Workers frontend, Render Free backend, and Layerbase PostgreSQL. These are maintainer-reported endpoints, not live verified in this audit. Render Free may sleep; Layerbase availability and quota are external dependencies. A free deployment cannot guarantee uninterrupted service through a deadline. Deployment and backup steps/risks are in [docs/DEPLOYMENT_RUNBOOK.md](docs/DEPLOYMENT_RUNBOOK.md). No automatic cleanup/archival, verified independent backup restore, or demonstrated zero-cost failover is claimed.

## 18. Evidence and limits

The latest reported Docker-backed backend validation is 138/138 tests passing; frontend evidence is 10 component and 9 protocol tests, with lint/typecheck/build passing. One prior local 50-client benchmark reported p50/p95 near 100/248 ms using record-creation-to-receipt timestamps. These are local evidence only. Current public URLs, health, public GitHub visibility, real Groq request acceptance, Groq quota behavior, multi-instance operation, 100,000-client capacity, and continuous availability remain unverified.
