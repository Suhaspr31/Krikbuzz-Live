# Krikbuzz Live

Krikbuzz Live is a real-time, AI-assisted cricket match centre for the India AI Open Full Stack Developer Build challenge. KL-002 establishes the project foundation: a Spring Boot API with a public health endpoint, a responsive React shell that checks API health, and local PostgreSQL infrastructure. Cricket scoring, accounts, match data, realtime delivery, predictions, chat and AI are not implemented.

## Planned architecture

A modular monolith: Spring Boot (Java, Maven Wrapper), Spring Security bearer-token authentication, PostgreSQL, and Spring WebSocket on the backend; React, TypeScript, Vite, and Tailwind CSS on the frontend. PostgreSQL is the source of truth for deliveries and sequence allocation. WebSocket carries committed delivery events; REST supports history, predictions, chat, and match questions. AI calls sit behind bounded asynchronous adapters so provider failure cannot block scoring or delivery fan-out.

## Development stages

1. KL-002: project foundation, health endpoint, frontend shell and local PostgreSQL workflow (current).
2. KL-003: schema/migrations, common API conventions and PostgreSQL integration test setup.
3. Implement replay-safe WebSocket delivery and the single-instance demo simulator.
4. Implement predictions, leaderboard, chat moderation, and grounded asynchronous AI features.
5. Build responsive accessible frontend, then complete automated verification and deployment documentation/configuration.

## Current status

KL-001 documentation and KL-002 foundation. Only `GET /api/health` is implemented on the backend. Frontend currently shows connection/loading/unavailable states and a placeholder match centre. No full match functionality is implemented. See [implementation plan](docs/IMPLEMENTATION_PLAN.md), [requirements](docs/SRS.md), [architecture](docs/HLD.md), and [deployment strategy](docs/DEPLOYMENT_STRATEGY.md).

## Local prerequisites and constraints

Requirements: Java 25, Node.js 22, npm, Git and Docker Desktop. Global Maven is not needed; use `backend/mvnw.cmd` on Windows or `./mvnw` on macOS/Linux. Spring Boot 4.2.1 is selected. PostgreSQL 17 runs through Docker Compose. Copy `.env.example` to `.env` and change local credentials as appropriate; `.env` is ignored by Git.

### Start local development

From the repository root, start PostgreSQL:

```powershell
docker compose --env-file .env -f infra/docker-compose.yml up -d
docker compose --env-file .env -f infra/docker-compose.yml ps
```

Start backend in another terminal:

```powershell
cd backend
./mvnw.cmd spring-boot:run
```

Start frontend in a third terminal:

```powershell
cd frontend
npm ci
npm run dev
```

Open `http://localhost:5173`. The frontend requests `GET http://localhost:8080/api/health`. The API base can be changed with `VITE_API_BASE_URL` (Vite environment variables must be available when starting/building the frontend).

### Checks

```powershell
cd backend
./mvnw.cmd test
Invoke-RestMethod http://localhost:8080/api/health
```

Expected response: `{"status":"ok"}` with HTTP 200, including without authentication. Frontend checks:

```powershell
cd frontend
npm ci
npm run typecheck
npm run build
```

### Environment variables

`POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT` configure local Compose. `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, and `SERVER_PORT` configure the backend. `VITE_API_BASE_URL` configures the frontend health client. Example values are development-only; never reuse them for a public deployment.

## Known limitations

The health endpoint is process liveness, not proof that PostgreSQL is ready. Flyway is wired but no domain migrations/schema exist. Health is the only implemented API. The frontend is a shell, not a scoreboard. Signup/login, role management, scoring, WebSocket, simulator, predictions, chat and AI are not implemented. Local Docker is the primary development setup; no public uptime is promised.

## Next milestone

KL-003: establish the database schema and initial migration approach, common error/configuration conventions and PostgreSQL-backed integration test setup. No Git commit is made automatically.

## Documentation

- [SRS](docs/SRS.md) · [HLD](docs/HLD.md) · [LLD](docs/LLD.md)
- [Database design](docs/DATABASE_DESIGN.md) · [API contract](docs/API_CONTRACT.md)
- [Traceability](docs/REQUIREMENTS_TRACEABILITY.md) · [Test strategy](docs/TEST_STRATEGY.md)
- [Deployment strategy](docs/DEPLOYMENT_STRATEGY.md) · [Implementation plan](docs/IMPLEMENTATION_PLAN.md)
- [Architecture decisions](docs/adr/)
