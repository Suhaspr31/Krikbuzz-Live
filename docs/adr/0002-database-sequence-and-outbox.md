# ADR 0002: Database sequence allocation and transactional outbox

- **Status:** Accepted for MVP planning
- **Date:** 2026-12-22

## Context

Clients need monotonic per-match sequence numbers and complete reconnect replay. A process can fail after committing a delivery but before notifying WebSocket clients.

## Decision

Lock the match row and allocate sequence in the same transaction as delivery, score-state and outbox writes. Relay committed outbox rows asynchronously. Replay reads the durable delivery ledger. Clients deduplicate by match and sequence.

## Consequences

Sequence and score are atomic and reconnect survives process failure. Outbox relay is at-least-once, so duplicate transport delivery is possible and must be idempotent. A single row lock serializes a match's scoring, which fits one simulated match; measure contention before scaling.
