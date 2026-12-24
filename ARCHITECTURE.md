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
  Match --> PG[(PostgreSQL 17)]
  Predict --> PG
  Chat --> PG
  Ask --> PG
  Match --> Outbox[Transactional outbox]
  Outbox --> WS
  Ask -. optional Spring AI provider .-> Gemini[Google GenAI]
```

## Backend modules

- `match`, `scoring`, `persistence`: lock the current match state, calculate delivery effects, and persist delivery plus outbox atomically. Sequence numbers come from committed PostgreSQL rows.
- `realtime`: validates the match/cursor handshake, replays committed rows, then sends live events through bounded executors and per-session queues. Client cursors detect duplicates and gaps.
- `auth`: BCrypt password hashes, signed JWT validation, and role-based authorization. Signing key is required from the environment; no production key is checked in.
- `prediction`: authenticated FAN submissions target unopened overs. Settlement and leaderboard totals are durable and idempotent.
- `chat`: authenticated sends, database-owned sender identity, deterministic moderation/rate limits and a separate chat cursor/replay stream.
- `ai`: database-grounded snapshots, deterministic answers/commentary, response number/size guards, per-user limits, provider budgets and bounded provider execution.

## AI modes and trust boundaries

`AI_PROVIDER=none` is the default and uses deterministic no-key behavior. `AI_PROVIDER=google-genai` selects the optional Spring AI Gemini adapter and requires an externally supplied API key. The provider path has not been validated with a live model key in this repository evidence; do not represent fallback responses as LLM output. User questions and labels from match data are treated as untrusted input. The provider has no application tools or write access. Scores and scoring decisions never depend on AI.

## Persistence and failure handling

PostgreSQL is the source of truth. Delivery/outbox and chat writes use transaction boundaries; WebSocket is a delivery path, not the ledger. Reconnect replay reads persisted sequence history. Simulator leases use UUID ownership and fencing generations. Database-backed tests use disposable Testcontainers, and the Playwright harness uses an independent container with no volume.

## Deployment boundary

The checked-in Compose file is a local PostgreSQL development service, not a public production stack. No public HTTPS/WSS URL, managed database, uptime monitor, restart/reboot proof or public-demo evidence is currently verified. Production must inject database/JWT/provider secrets, use persistent PostgreSQL, terminate TLS, restrict origins and restart services safely. No deployment is represented by this architecture document.
