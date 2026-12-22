# Krikbuzz Live

Krikbuzz Live is a real-time, AI-assisted cricket match centre for the India AI Open Full Stack Developer Build challenge. KL-003 provides a Spring Boot API foundation, public health endpoint, responsive React shell, PostgreSQL 17 schema and persistence models. Scoring calculations, accounts, realtime delivery, prediction logic, chat workflows and AI are not implemented.

## Planned architecture

A modular monolith: Spring Boot (Java, Maven Wrapper), Spring Security bearer-token authentication, PostgreSQL, and Spring WebSocket on the backend; React, TypeScript, Vite, and Tailwind CSS on the frontend. PostgreSQL is the source of truth for deliveries and sequence allocation. WebSocket carries committed delivery events; REST supports history, predictions, chat, and match questions. AI calls sit behind bounded asynchronous adapters so provider failure cannot block scoring or delivery fan-out.

## Development stages

1. KL-002: project foundation, health endpoint, frontend shell and local PostgreSQL workflow (complete).
2. KL-003: schema, migrations, domain mappings and transactional persistence seam (implemented; DB integration verification awaits Docker access).
3. Implement replay-safe WebSocket delivery and the single-instance demo simulator.
4. Implement predictions, leaderboard, chat moderation, and grounded asynchronous AI features.
5. Build responsive accessible frontend, then complete automated verification and deployment documentation/configuration.

## Current status

KL-001 documentation plus KL-002/KL-003 foundations. `GET /api/health` is the only public API. Database entities and transaction primitives exist, but no match scoring endpoint or complete domain workflow exists. Frontend shows API status and a placeholder match centre. See [implementation plan](docs/IMPLEMENTATION_PLAN.md), [requirements](docs/SRS.md), [architecture](docs/HLD.md), and [deployment strategy](docs/DEPLOYMENT_STRATEGY.md).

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

### Database verification and timezone

Spring Boot connects to local PostgreSQL at port `5433` by default. PostgreSQL integration tests use disposable PostgreSQL 17 Testcontainers, not the Compose volume. Run `cd backend; .\mvnw.cmd clean test`; if Docker Desktop is unavailable, the database integration tests are reported as skipped and migration/schema validation is still outstanding. Application/JDBC/Hikari timestamps use UTC (`Instant`, Hibernate JDBC timezone, session `SET TIME ZONE 'UTC'`, and JVM default UTC); this avoids JVM timezone names that PostgreSQL may reject.

## Known limitations

The health endpoint is process liveness, not proof PostgreSQL is ready. Schema and migration files are present, but migration execution/schema validation were not verified because Docker daemon access was unavailable. Health is the only implemented API. Frontend is a shell, not a scoreboard. Signup/login, scoring rules and APIs, WebSocket, simulator, prediction logic, chat workflow and AI are not implemented. Local Docker is the primary development setup; no public uptime is promised.

## Next milestone

KL-004: implement secure signup/login and role authorization using the user entity, after verifying KL-003 migrations and schema against PostgreSQL 17. No Git commit is made automatically.

## Documentation

- [SRS](docs/SRS.md) · [HLD](docs/HLD.md) · [LLD](docs/LLD.md)
- [Database design](docs/DATABASE_DESIGN.md) · [API contract](docs/API_CONTRACT.md)
- [Traceability](docs/REQUIREMENTS_TRACEABILITY.md) · [Test strategy](docs/TEST_STRATEGY.md)
- [Deployment strategy](docs/DEPLOYMENT_STRATEGY.md) · [Implementation plan](docs/IMPLEMENTATION_PLAN.md)
- [Architecture decisions](docs/adr/)
