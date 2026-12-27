# Krikbuzz Live Architecture

## System shape

Krikbuzz Live is a Spring Boot modular monolith with a React client. PostgreSQL stores match state, immutable deliveries, sequence cursors, outbox records, predictions, awards and chat. REST is authoritative for reads and writes; WebSocket transports committed match and chat events.

```mermaid
flowchart LR
  Browser[React + TypeScript] -->|REST / HTTPS| API[Spring Boot API]
  Browser <-->|WSS: ball stream and replay| WS[WebSocket handlers]
  Browser <-->|WSS: authenticated chat| ChatWS[Chat WebSocket]
  API --> Auth[Spring Security + JWT]
  API --> Match[Match and scoring]
  API --> Predict[Predictions and settlement]
  API --> Chat[Chat and moderation]
  API --> Ask[Ask and commentary]
  Match --> PG[(PostgreSQL 17 local tests / Layerbase PostgreSQL 19 deployment)]
  Predict --> PG
  Chat --> PG
  Ask --> PG
  Match --> Outbox[Transactional outbox]
  Outbox --> WS
  Ask -. optional provider .-> Gemini[Google GenAI via Spring AI]
  Ask -. optional provider .-> Groq[Groq OpenAI-compatible API]
```

## Backend modules

- `match`, `scoring`, `persistence`: lock the current match state, calculate delivery effects, and persist delivery plus outbox atomically. Sequence numbers come from committed PostgreSQL rows.
- `realtime`: validates the match/cursor handshake, replays committed rows, then sends live events through bounded executors and per-session queues. Client cursors detect duplicates and gaps.
- `auth`: BCrypt password hashes, signed JWT validation, and role-based authorization. Signing key is required from the environment; no production key is checked in.
- `prediction`: authenticated FAN submissions target unstarted overs. The server exposes the next unstarted over and accepts future-over entries before their first committed delivery; both prediction and scoring take the match row lock. The simulator does not pause for a prediction countdown. Settlement and leaderboard totals are durable and idempotent.
- `chat`: authenticated sends, database-owned sender identity, deterministic moderation/rate limits and a separate chat cursor/replay stream.
- `ai`: database-grounded snapshots, deterministic answers/commentary, response number/size guards, per-user limits, provider budgets and bounded provider execution.

## AI modes and trust boundaries

`AI_PROVIDER=none` is the default and uses deterministic no-key behavior. `AI_PROVIDER=google-genai` selects the Spring AI Gemini adapter; `AI_PROVIDER=groq` selects the Groq OpenAI-compatible adapter. Both require an externally supplied server-side API key. Current Groq model selection separates generation (`GROQ_MODEL`) from safety moderation (`GROQ_MODERATION_MODEL`). The repository verifies provider behavior with local HTTP and mocked integration tests; it has not made a live Groq request or measured live quota. Do not represent fallback responses as LLM output. User questions, chat text and labels from match data are treated as untrusted input. The provider has no application tools or write access. Scores and scoring decisions never depend on AI.

Commentary is queued after the delivery transaction commits and processed asynchronously, so provider latency cannot delay scoring or WebSocket fan-out. Calls have per-purpose budgets and per-model rolling caps/cooldowns; a Groq `Retry-After` applies to the model that returned 429. Default application caps are 10 commentary, 5 Ask, and 20 moderation calls per hour, with a separate 20/hour cap for each model. At the three-second simulator cadence this cannot produce LLM commentary for every ball; deterministic commentary is the explicit overflow path. AI moderation is opt-in with `AI_CHAT_MODERATION_ENABLED=true`. Its policy requires strict JSON with a violation bit, category, and rationale; rejection returns 422, while unavailable or invalid moderation fails closed with 503 before persistence or broadcast.

## Persistence and failure handling

PostgreSQL is the source of truth. Delivery/outbox and chat writes use transaction boundaries; WebSocket is a delivery path, not the ledger. Reconnect replay reads persisted sequence history. Simulator leases use UUID ownership and fencing generations. Database-backed tests use disposable Testcontainers, and the Playwright harness uses an independent container with no volume.

## Deployment boundary

The checked-in Compose file is a local PostgreSQL development service, not a public production stack. The operator reports a Layerbase PostgreSQL 19 database and Render/Cloudflare deployment; this checkout audit did not connect to production, verify the public HTTPS/WSS URL, check uptime monitoring, or execute a reboot recovery drill. Production must inject database/JWT/provider secrets, use persistent PostgreSQL, terminate TLS, restrict origins and restart services safely. No deployment state is changed by this architecture document.
