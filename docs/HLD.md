# High-Level Design

**Status:** proposed design; no components implemented.

## Context and deployment shape

```mermaid
flowchart LR
  Fan[Fan browser: React / TypeScript] -->|HTTPS REST + WSS| App[Spring Boot modular monolith]
  Admin[Admin browser] -->|HTTPS REST + WSS| App
  App -->|transactions, replay reads| DB[(PostgreSQL)]
  App -. bounded async requests .-> AI[Gemini / Groq adapter]
  App -->|health, logs| Ops[Host / operator]
```

Backend modules: identity/access, match/scoring, realtime, predictions/leaderboard, chat/moderation, AI, and shared configuration/error handling. Modules share one process and database; internal calls use application services. PostgreSQL owns durable state and sequence order. An external AI provider is non-authoritative.

## Delivery and reconnect

Each score operation locks the match sequence row, allocates `last_seq + 1`, inserts the delivery and updates score in the same transaction. After commit, publish an event. A crash after commit but before publish is repaired by periodic/outbox polling (recommended transactional outbox) or reconnect history; the MVP design chooses an outbox row written in the scoring transaction and asynchronously relayed. Outbox events are at-least-once; clients deduplicate by `(matchId, seq)`.

For replay/live handoff, subscribe to the match event stream first and buffer new events, then read persisted events after the supplied cursor in ascending sequence. Emit replay through a captured high-water mark, then drain buffered events strictly above that mark in order and continue live. Serialize this transition per connection. A bounded buffer overflow closes with a retryable status so client reconnects from its last applied sequence. Database remains recovery source; no in-memory-only broadcast is authoritative.

```mermaid
sequenceDiagram
  participant C as Client (lastSeq)
  participant W as WebSocket session
  participant E as Event relay
  participant D as PostgreSQL
  C->>W: connect matchId, since
  W->>E: subscribe and buffer
  W->>D: read balls seq > since, ordered
  D-->>W: replay rows through high-water H
  W-->>C: replay events in sequence
  E-->>W: buffered events > H
  W-->>C: ordered buffered events, then live
```

## Simulator

Initially one process runs one `demo` simulator. Acquire a database-backed per-match lease/row lock before starting; use generation/cycle identifier and a fenced lease owner so stale workers cannot score after restart. Each cycle transitions match and innings in one transaction, resets cycle-local fields only where rules require, and never resets sequence. JVM scheduling is approximate; persist next state so restart can resume safely. Multi-instance deployment needs lease expiry/fencing and is not assumed until tested.

## Resilience and security

JWT authentication for REST and WebSocket handshake; authorize admin actions on server. Password hashes and secrets only. Validate inputs at API boundary. AI adapters have deadlines, bounded executor/queue, concurrency limits and fallback messages; delivery persistence/broadcast never waits on model completion. AI question context is built from verified database queries with explicit facts; unsupported facts yield refusal. Consistent error envelope and correlation IDs. Health endpoint indicates process availability; production readiness should separately check database.

## Trade-offs

One Spring Boot service minimizes operational cost and complexity. PostgreSQL sequence allocation via row lock is understandable and transactional. Durable outbox costs a table/relay but closes the commit-to-broadcast crash gap. A free host may sleep or terminate, so the demo simulator cannot be claimed to run continuously on such a host; local Docker or an always-on machine is the reliable fallback within ₹0.
