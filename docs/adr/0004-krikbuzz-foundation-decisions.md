# ADR 0004: KL-002 foundation and clarified MVP rules

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

KL-002 fixes Java 25, Spring Boot 4.2.x, Maven Wrapper, PostgreSQL 17, Flyway, Docker Compose and React/TypeScript/Vite. It also resolves previously open match semantics and WebSocket security choices.

## Decisions

- Use Spring Boot 4.2.1 with Java 25 and Maven Wrapper; local toolchain remains to be verified by the build.
- Start with simplified T20 scoring: legal and illegal deliveries, wides, no-balls, wickets, extras and strike rotation. Illegal wides/no-balls do not advance legal-ball count. Detailed edge cases (penalty runs, retired hurt) are out of the current foundation scope.
- Prediction buckets count all team runs in an over, including extras.
- Chat moderation fails closed: if moderation is unavailable or indeterminate, do not publish or persist the message as accepted.
- Match-ball WebSocket subscriptions may be public. Privileged operations require server-verified authentication. Never place JWTs in WebSocket query parameters.
- Local Docker is the primary development environment; public hosting is subject to free-tier limits.

## Consequences

The health endpoint and foundation can be developed without implementing domain features. Public match delivery does not grant permission to submit predictions, chat, or trigger admin actions. Operators must not interpret a successful local foundation as proof of production readiness or permanent free hosting.
