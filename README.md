# Krikbuzz Live

Krikbuzz Live is planned as a real-time, AI-assisted cricket match centre for the India AI Open Full Stack Developer Build challenge. This repository currently contains project folders only. **The application has not yet been implemented.** No backend, frontend, migrations, automated tests, or deployment configuration are present.

## Planned architecture

A modular monolith: Spring Boot (Java, Maven Wrapper), Spring Security bearer-token authentication, PostgreSQL, and Spring WebSocket on the backend; React, TypeScript, Vite, and Tailwind CSS on the frontend. PostgreSQL is the source of truth for deliveries and sequence allocation. WebSocket carries committed delivery events; REST supports history, predictions, chat, and match questions. AI calls sit behind bounded asynchronous adapters so provider failure cannot block scoring or delivery fan-out.

## Development stages

1. KL-002: establish the build skeleton, Java toolchain and Maven Wrapper, configuration, health endpoint, and local Docker database workflow.
2. Implement schema/migrations, authentication, match reads, transactional scoring and delivery history.
3. Implement replay-safe WebSocket delivery and the single-instance demo simulator.
4. Implement predictions, leaderboard, chat moderation, and grounded asynchronous AI features.
5. Build responsive accessible frontend, then complete automated verification and deployment documentation/configuration.

## Current status

KL-001 requirements and architecture documentation only. All features above are plans, not working functionality. See [implementation plan](docs/IMPLEMENTATION_PLAN.md), [requirements](docs/SRS.md), [architecture](docs/HLD.md), and [deployment strategy](docs/DEPLOYMENT_STRATEGY.md).

## Local prerequisites and constraints

The supplied environment has JDK 25, Node.js 22, npm, Git, and Docker. Global Maven is unavailable; use a committed Maven Wrapper in the backend when KL-002 establishes the build. Pin a Spring Boot-supported JDK/toolchain after checking the selected Spring Boot release; do not assume JDK 25 is supported by every dependency. No packages or services have been installed or initialized as part of KL-001. The project targets ₹0 additional budget; free-tier quotas and sleep behavior are deployment constraints, not guarantees.

## Documentation

- [SRS](docs/SRS.md) · [HLD](docs/HLD.md) · [LLD](docs/LLD.md)
- [Database design](docs/DATABASE_DESIGN.md) · [API contract](docs/API_CONTRACT.md)
- [Traceability](docs/REQUIREMENTS_TRACEABILITY.md) · [Test strategy](docs/TEST_STRATEGY.md)
- [Deployment strategy](docs/DEPLOYMENT_STRATEGY.md) · [Implementation plan](docs/IMPLEMENTATION_PLAN.md)
- [Architecture decisions](docs/adr/)
