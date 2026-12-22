# ADR 0001: Modular monolith

- **Status:** Accepted for MVP planning
- **Date:** 2026-12-22

## Context

The challenge requires real-time scoring, secure APIs, AI integrations and a zero-additional-budget deployment with a short delivery window. There is no existing application code.

## Decision

Use one Spring Boot process divided into modules with explicit responsibilities and one PostgreSQL database. Use React as a separate frontend build. Keep AI provider integration behind an interface.

## Consequences

The deployment and transactions are simpler and cheaper than microservices. Modules can be tested independently. Process-level isolation is limited, and multiple backend instances require database coordination for simulation, rate limits and event relay. Do not split services unless actual requirements justify the operational cost.
