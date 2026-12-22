# ADR 0003: Bounded asynchronous AI with verified facts

- **Status:** Accepted for MVP planning
- **Date:** 2026-12-22

## Context

AI provider latency, quota limits and generated errors must not stall the real-time score path. Ask-the-Match must not fabricate numerical facts.

## Decision

Use an `AiProvider` abstraction, bounded asynchronous work with timeouts/concurrency limits, and a database fact-query layer that supplies the only allowed facts to question answering. Refuse unsupported questions. Commentary is generated after delivery commit and is not required to broadcast the delivery.

## Consequences

Provider changes are localized and failures are contained. Commentary may arrive late or be unavailable. Grounding checks require explicit evidence validation; prompts alone do not guarantee correctness. Free quotas and uptime remain external constraints.
