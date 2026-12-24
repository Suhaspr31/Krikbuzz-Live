# Krikbuzz Live

Krikbuzz Live is a real-time, AI-assisted cricket match centre for the India AI Open Full Stack Developer Build challenge. KL-006 adds ordered ball WebSocket fan-out and replay; KL-007 adds authenticated over-run bucket predictions and leaderboards; KL-008 adds authenticated fan chat, durable history and a separate chat WebSocket stream.

## Planned architecture

A modular monolith: Spring Boot (Java, Maven Wrapper), Spring Security bearer-token authentication, PostgreSQL, and Spring WebSocket on the backend; React, TypeScript, Vite, and Tailwind CSS on the frontend. PostgreSQL is the source of truth for deliveries and sequence allocation. WebSocket carries committed delivery events; REST supports history, predictions, chat, and match questions. AI calls sit behind bounded asynchronous adapters so provider failure cannot block scoring or delivery fan-out.

## Development stages

1. KL-002: project foundation, health endpoint, frontend shell and local PostgreSQL workflow (complete).
2. KL-003: schema, migrations, domain mappings and transactional persistence seam (implemented).
3. KL-004: signup/login and server-side role authorization (implemented; verify DB tests when Docker is available).
4. KL-005: scoring rules and transactional delivery/outbox persistence, public match APIs, and a continuous demo simulator.
5. KL-006: bounded WebSocket fan-out, replay handoff, and reconnect contract.
6. Add predictions, chat and grounded AI in dependency order, then complete the match centre frontend and deployment preparation.

## Current status

KL-011A frontend QA is verified on Windows: ESLint, typecheck, production build, 8 React component tests, 9 Node protocol tests and 2 Chromium Playwright tests passed; browser axe reported zero violations. The updated backend has 92 tests; the latest Codex run passed 34 and skipped 58 because Docker was inaccessible. The user's Docker-enabled Windows rerun is pending, as is a GitHub Actions run of the expanded workflow. KL-011A is not release-ready until both gates pass. See [the acceptance matrix](docs/E2E_ACCEPTANCE_MATRIX.md). No deployment activity is included in KL-011A.

KL-001 documentation plus KL-002–KL-009 backend foundations. Health/auth, match reads, scoring, delivery/outbox persistence, separate ball/chat WebSocket streams, predictions/leaderboards, chat, grounded Ask and asynchronous commentary are implemented. Spring AI is the optional provider adapter; deterministic moderation remains active and semantic AI moderation is deferred. PostgreSQL integration verification requires Docker. See [implementation plan](docs/IMPLEMENTATION_PLAN.md), [requirements](docs/SRS.md), [API contract](docs/API_CONTRACT.md), and [database design](docs/DATABASE_DESIGN.md).

## KL-009 AI configuration

The backend uses Spring AI 2.1.1, compatible with the selected Spring Boot 4.2.1 and Java 25 baseline. `AI_PROVIDER=none` is the default, so deterministic Ask answers and persisted fallback commentary need no API key. To enable the optional Google GenAI ChatClient, set `AI_PROVIDER=google-genai` and provide `GEMINI_API_KEY` in the server environment; optionally set `GEMINI_MODEL` (default `gemini-2.5-flash-lite`). Never put a production key in source control. Limits are configurable through `AI_ASK_RATE_PER_MINUTE`, `AI_MAX_CALLS_PER_HOUR`, `AI_COOLDOWN_SECONDS`, `AI_TIMEOUT_MS`, and `AI_QUEUE_CAPACITY`. Semantic AI moderation is not implemented; existing deterministic moderation remains active.

## Local prerequisites and constraints

Requirements: Java 25, Node.js 22, npm, Git and Docker Desktop. Global Maven is not needed; use `backend/mvnw.cmd` on Windows or `./mvnw` on macOS/Linux. Spring Boot 4.2.1 is selected. PostgreSQL 17 runs through Docker Compose. For a new local database, run `./tools/setup-local-env.ps1` in PowerShell; it creates an ignored `.env` with generated database and JWT secrets and refuses to overwrite an existing file. `.env` and credential files are ignored by Git.

### Start local development

From the repository root, start PostgreSQL:

```powershell
docker compose --env-file .env -f infra/docker-compose.yml up -d
docker compose --env-file .env -f infra/docker-compose.yml ps
```

Start backend in another terminal. Import the ignored `.env` values into this PowerShell process without printing them:

```powershell
cd backend
Get-Content ..\.env | ForEach-Object {
  if ($_ -match '^([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process')
  }
}
./mvnw.cmd spring-boot:run
```

The Compose password initializes a new PostgreSQL volume only. For an existing volume, changing `POSTGRES_PASSWORD` does not change the database role password and this workflow never deletes or recreates that volume. Keep the current local password in the ignored `.env`, or connect to the existing database and use PostgreSQL's interactive `\password <role>` command to rotate the role in place; then set both `POSTGRES_PASSWORD` and `DATABASE_PASSWORD` in `.env` to the new value. Restart the backend after the update.

Copy the safe frontend sample to `frontend/.env` if you want to set a proxy target or API origin. Leave both Vite URLs blank for the Vite dev proxy.

Start frontend in a third terminal:

```powershell
cd frontend
npm ci
npm run dev
```

Open `http://localhost:5173`. The frontend requests `GET http://localhost:8080/api/health`. The API base can be changed with `VITE_API_BASE_URL` (Vite environment variables must be available when starting/building the frontend).

The KL-010 match centre includes the public scoreboard/ball stream, commentary, account dialog, prediction and leaderboard panels, fan chat and Ask the Match. JWTs are memory-only and cleared on logout or 401; after reload, sign in again. Leave `VITE_API_BASE_URL` and `VITE_WS_BASE_URL` blank for the Vite proxy. See [frontend integration notes](docs/FRONTEND_INTEGRATION.md) for API and reconnect behavior.

Frontend checks from `frontend`: `npm ci`, `npm run build`, `npm run lint`, and `npm run test -- --run`.

### WebSocket validation

The backend defaults to the `demo` simulator and outbox dispatcher enabled. A browser console can inspect events and reconnect from its last processed cursor:

```javascript
const ws = new WebSocket("ws://localhost:8080/ws?matchId=demo&since=0");
ws.onmessage = event => console.log(JSON.parse(event.data));
// Reconnect with the last fully processed seq, for example:
// new WebSocket("ws://localhost:8080/ws?matchId=demo&since=42")
```

From the repository root, run the 50-spectator Node 22+ check with `node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 50 --seconds 10`. It reports sequence gaps, duplicates, reconnect coverage, and delivery-record timestamp latency estimates; it has not yet been run for a measured result.

### Prediction API

Create a FAN bearer token through `/api/auth/login`, then submit an immutable bucket prediction for an unopened over:

```powershell
$body = '{"cycle":1,"innings":1,"over":2,"bucket":"6-10"}'
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/matches/demo/predictions -Headers @{ Authorization = "Bearer $token" } -ContentType 'application/json' -Body $body
Invoke-RestMethod -Uri http://localhost:8080/api/matches/demo/predictions/me -Headers @{ Authorization = "Bearer $token" }
Invoke-RestMethod -Uri 'http://localhost:8080/api/matches/demo/leaderboard?page=0&size=50' -Headers @{ Authorization = "Bearer $token" }
```

Exact bucket earns 10 points, adjacent bucket 3, otherwise 0. A target over closes on the first committed delivery. See [API_CONTRACT.md](docs/API_CONTRACT.md) for partial-innings settlement and ranking semantics.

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

`POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, and `POSTGRES_PORT` configure local Compose. `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, and `SERVER_PORT` configure the backend. Database passwords and `JWT_SECRET_BASE64` have no application defaults. The local setup script generates fresh values for new databases; do not run it over an existing volume without first reconciling that volume's role password. Automated tests generate a separate in-memory 256-bit JWT key per test JVM. `JWT_ISSUER`, `JWT_AUDIENCE`, and `JWT_TTL_SECONDS` configure token validation/issuance. `CORS_ALLOWED_ORIGINS` sets the REST allowlist. `WEBSOCKET_ALLOWED_ORIGINS` sets the WebSocket browser-origin allowlist and defaults to the CORS origins. `CHAT_BLOCKED_TERMS` configures comma-separated deterministic moderation terms; empty by default. `CHAT_MAX_LENGTH` defaults to 500 Unicode code points. Chat WebSocket sessions default to 100 and replay to 128 records; both have bounded configuration. `OUTBOX_DISPATCHER_ENABLED` defaults true; `OUTBOX_POLL_INTERVAL_MS` defaults to 100. `DEMO_SIMULATOR_ENABLED` defaults true; `DEMO_SIMULATOR_INTERVAL_MS` defaults to 1500 and is constrained to 100–3000 ms. `ADMIN_BOOTSTRAP_ENABLED` defaults false; only when explicitly enabled are `ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD` consumed. `VITE_API_BASE_URL` configures the frontend health client. Never reuse local secrets for public deployments.

To provision a local admin, set `ADMIN_BOOTSTRAP_ENABLED=true`, `ADMIN_BOOTSTRAP_EMAIL`, and a unique `ADMIN_BOOTSTRAP_PASSWORD` of at least 12 characters in the backend process environment, then start the application. The bootstrap is disabled by default, never promotes an existing FAN account, and is idempotent for an existing ADMIN. Clear/disable the bootstrap variables after the admin account is created. There is no public role-change endpoint.

### Database verification and timezone

Spring Boot connects to local PostgreSQL at port `5433` by default. PostgreSQL integration tests use disposable PostgreSQL 17 Testcontainers, not the Compose volume. Run `cd backend; .\mvnw.cmd clean test`; if Docker Desktop is unavailable, the database integration tests are reported as skipped and migration/schema validation is still outstanding. Application/JDBC/Hikari timestamps use UTC (`Instant`, Hibernate JDBC timezone, session `SET TIME ZONE 'UTC'`, and JVM default UTC); this avoids JVM timezone names that PostgreSQL may reject.

## Known limitations

The health endpoint is process liveness, not proof PostgreSQL is ready. Database-backed auth/domain/realtime/prediction/chat tests require Docker/Testcontainers. The API has no refresh-token or logout/revocation flow; access tokens expire after 15 minutes by default. Scoring covers a defined demo subset of cricket Laws. Chat moderation is deterministic and cannot reliably identify nuanced abuse; rate limiting and live fan-out are single-instance only. Multi-instance chat needs a shared broker and distributed limiter. Prediction realtime notifications are deferred; REST remains authoritative. Local Docker is the primary development setup; no public uptime is promised.

## Documentation

- [SRS](docs/SRS.md) · [HLD](docs/HLD.md) · [LLD](docs/LLD.md)
- [Database design](docs/DATABASE_DESIGN.md) · [API contract](docs/API_CONTRACT.md)
- [Traceability](docs/REQUIREMENTS_TRACEABILITY.md) · [Test strategy](docs/TEST_STRATEGY.md)
- [Deployment strategy](docs/DEPLOYMENT_STRATEGY.md) · [Implementation plan](docs/IMPLEMENTATION_PLAN.md)
- [Architecture decisions](docs/adr/)
