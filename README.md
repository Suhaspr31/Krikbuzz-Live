# Krikbuzz Live

Krikbuzz Live is a real-time, AI-assisted cricket match centre for the India AI Open Full Stack Developer Build challenge. KL-005 adds transactional scoring, public match and ball history APIs, and a database-leased demo simulator. WebSocket delivery, prediction logic, chat workflows and AI are not implemented.

## Planned architecture

A modular monolith: Spring Boot (Java, Maven Wrapper), Spring Security bearer-token authentication, PostgreSQL, and Spring WebSocket on the backend; React, TypeScript, Vite, and Tailwind CSS on the frontend. PostgreSQL is the source of truth for deliveries and sequence allocation. WebSocket carries committed delivery events; REST supports history, predictions, chat, and match questions. AI calls sit behind bounded asynchronous adapters so provider failure cannot block scoring or delivery fan-out.

## Development stages

1. KL-002: project foundation, health endpoint, frontend shell and local PostgreSQL workflow (complete).
2. KL-003: schema, migrations, domain mappings and transactional persistence seam (implemented).
3. KL-004: signup/login and server-side role authorization (implemented; verify DB tests when Docker is available).
4. KL-005: scoring rules and transactional delivery/outbox persistence, public match APIs, and a continuous demo simulator.
5. Implement replay-safe WebSocket, simulator, predictions, chat and grounded AI in dependency order.
6. Complete the match centre frontend, load checks and deployment preparation.

## Current status

KL-001 documentation plus KL-002–KL-005 foundations. Health and auth endpoints, match reads, two-innings demo scoring, and persisted delivery history are implemented. WebSocket fan-out, predictions, chat and AI remain future work. Frontend shows API status and a placeholder match centre. See [implementation plan](docs/IMPLEMENTATION_PLAN.md), [requirements](docs/SRS.md), [architecture](docs/HLD.md), and [deployment strategy](docs/DEPLOYMENT_STRATEGY.md).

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
$env:JWT_SECRET_BASE64 = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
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

`POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT` configure local Compose. `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, and `SERVER_PORT` configure the backend. `JWT_SECRET_BASE64` is required and has no application fallback; generate a fresh local value as shown above. `JWT_ISSUER`, `JWT_AUDIENCE`, and `JWT_TTL_SECONDS` configure token validation/issuance. `CORS_ALLOWED_ORIGINS` sets the allowlist. `DEMO_SIMULATOR_ENABLED` defaults true; `DEMO_SIMULATOR_INTERVAL_MS` defaults to 1500 and is constrained to 100–3000 ms. `ADMIN_BOOTSTRAP_ENABLED` defaults false; only when explicitly enabled are `ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD` consumed. `VITE_API_BASE_URL` configures the frontend health client. Never reuse local secrets for public deployments.

To provision a local admin, set `ADMIN_BOOTSTRAP_ENABLED=true`, `ADMIN_BOOTSTRAP_EMAIL`, and a unique `ADMIN_BOOTSTRAP_PASSWORD` of at least 12 characters in the backend process environment, then start the application. The bootstrap is disabled by default, never promotes an existing FAN account, and is idempotent for an existing ADMIN. Clear/disable the bootstrap variables after the admin account is created. There is no public role-change endpoint.

### Database verification and timezone

Spring Boot connects to local PostgreSQL at port `5433` by default. PostgreSQL integration tests use disposable PostgreSQL 17 Testcontainers, not the Compose volume. Run `cd backend; .\mvnw.cmd clean test`; if Docker Desktop is unavailable, the database integration tests are reported as skipped and migration/schema validation is still outstanding. Application/JDBC/Hikari timestamps use UTC (`Instant`, Hibernate JDBC timezone, session `SET TIME ZONE 'UTC'`, and JVM default UTC); this avoids JVM timezone names that PostgreSQL may reject.

## Known limitations

The health endpoint is process liveness, not proof PostgreSQL is ready. Database-backed auth and domain tests require Docker/Testcontainers. The API has no refresh-token or logout/revocation flow; access tokens expire after 15 minutes by default. No rate limiting or account lockout is included yet. The scoring rules cover a defined demo subset of cricket Laws; player statistics and rare dismissal/extras edge cases are not calculated. WebSocket, predictions, chat, AI, and full frontend remain future work. Local Docker is the primary development setup; no public uptime is promised.

## Next milestone

KL-006: add replay-safe WebSocket handoff using committed event history. No Git commit is made automatically.

## Documentation

- [SRS](docs/SRS.md) · [HLD](docs/HLD.md) · [LLD](docs/LLD.md)
- [Database design](docs/DATABASE_DESIGN.md) · [API contract](docs/API_CONTRACT.md)
- [Traceability](docs/REQUIREMENTS_TRACEABILITY.md) · [Test strategy](docs/TEST_STRATEGY.md)
- [Deployment strategy](docs/DEPLOYMENT_STRATEGY.md) · [Implementation plan](docs/IMPLEMENTATION_PLAN.md)
- [Architecture decisions](docs/adr/)
