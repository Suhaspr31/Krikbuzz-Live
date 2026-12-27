# Krikbuzz Live

Krikbuzz Live is a real-time cricket match centre for fans. It combines a durable ball-by-ball match ledger with live delivery broadcasting, fan predictions, chat, and explainable match questions.

> **Public demo:** Not yet verified. No public HTTPS/WSS URL is available to list. A local development server is not a public demo. The required availability window is through February 1, 2027, 11:59 PM IST (18:29 UTC); this has not been verified.

## Problem and solution

Fans often see scores, commentary, predictions and discussion in separate places. Krikbuzz Live puts a live scoreboard, ordered delivery feed, predictions/leaderboard, moderated chat and match-aware Q&A in one match centre. PostgreSQL is authoritative for score-affecting deliveries and sequence numbers; WebSocket clients can replay missed committed events after reconnecting.

## Features

- Live score, cricket over notation, recent deliveries and ordered `/ws` replay.
- JWT signup/sign-in with FAN/ADMIN authorization.
- Immutable over-run bucket predictions with transactional settlement and leaderboard.
- Persistent fan chat with deterministic moderation and replay.
- Match-grounded Ask and post-delivery commentary. Deterministic no-key behavior works without a provider account.
- Optional Spring AI Google GenAI adapter. It is disabled by default and has not been validated with a live model key in the current evidence.

## Screenshots and demo

Screenshots from a verified public deployment are **not available yet**; no mock screenshot is presented as production evidence.

| Resource | Status |
|---|---|
| Public HTTPS demo | Pending deployment and live verification |
| Public WSS match endpoint | Pending deployment and live verification |
| Local browser UI | Run the development setup below |

When a public demo is verified, add its URL and genuine desktop/mobile screenshots here. Do not submit localhost or a sleeping preview as the live service.

## Architecture

See the root [ARCHITECTURE.md](ARCHITECTURE.md), [deployment strategy](docs/DEPLOYMENT_STRATEGY.md), [public deployment runbook](docs/DEPLOYMENT_RUNBOOK.md), and [Layerbase PostgreSQL guide](docs/LAYERBASE_POSTGRES.md). This is a modular Spring Boot monolith with React/Vite, PostgreSQL, a transactional outbox, bounded WebSocket fan-out, and optional Spring AI. Production Compose files are a deployment foundation; they do not prove a public deployment or hosted database is provisioned.

## Technology

- Java 25, Spring Boot 4.2.1, Spring Security, Spring WebSocket, Spring AI 2.1.1.
- PostgreSQL 17, Flyway, Maven Wrapper, Testcontainers.
- React 19, TypeScript 5.9, Vite 7, Tailwind CSS.
- ESLint, Vitest, React Testing Library, Playwright Chromium and axe-core.

## Reviewer walkthrough

No publicly verifiable demo URL is recorded in this README. The operator has reported a working deployment, but this audit did not probe production. In a verified deployment, match score, delivery stream and commentary are intended to be public; signup is required for FAN predictions, chat and Ask. The deterministic `AI_PROVIDER=none` route does not need an API key and is not an LLM. Admin simulation must not be exposed to anonymous or FAN users.

For local review, follow [the setup instructions](#run-locally). Start the backend and frontend, open `http://localhost:5173`, and verify `/api/health` responds with `{"status":"ok"}`. This is local-only evidence, not a public demo claim.

## Run locally

Prerequisites: Java 25, Node.js 22, npm and Docker Desktop.

From PowerShell at the repository root, create an ignored local env file if this is a new database:

```powershell
.\tools\setup-local-env.ps1
docker compose --env-file .env -f infra/docker-compose.yml up -d
```

The setup script refuses to overwrite an existing `.env`. Keep the existing PostgreSQL volume and its role password. A Compose `POSTGRES_PASSWORD` change does not rotate the password stored in an initialized volume; use PostgreSQL `\\password <role>` interactively and update the ignored env file if rotation is needed.

Start backend in another terminal. This imports values without printing them:

```powershell
cd backend
Get-Content ..\.env | ForEach-Object {
  if ($_ -match '^([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process')
  }
}
.\mvnw.cmd spring-boot:run
```

Start frontend in a third terminal:

```powershell
cd frontend
npm ci
npm run dev
```

The Compose service is bound to loopback. Do not expose it directly to the internet. New local setups use generated DB/JWT secrets; production secrets have no application defaults.

## Tests and evidence

Latest reported Windows frontend evidence: ESLint, typecheck and production build passed; Vitest 8/8; Node protocol 9/9; Playwright Chromium 2/2; browser axe reported zero violations. The later workspace includes additional E2E password hardening and AI evaluation tests, so repeat the affected tests before treating those exact changes as verified.

KL-011C focused Java run: 20 tests, 13 passed, 7 skipped, 0 failures/errors; the skipped `AuthIntegrationTest` requires unavailable Docker. KL-011C full `clean verify`: 95 discovered, 37 passed, 58 skipped, 0 failures/errors, `BUILD SUCCESS`; all Docker-backed PostgreSQL tests were skipped. A prior 90/90 backend result applies to older code only.

```powershell
# Frontend
cd frontend
npm run lint
npm run typecheck
npm test
npm run build
npm run test:e2e

# Backend (Docker enabled, test JVM in UTC)
cd ..\backend
.\mvnw.cmd "-DargLine=-Duser.timezone=UTC" clean verify

# Reproducible 10, 25 and 50-client local WebSocket scenarios, while backend is live
cd ..
node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 10 --seconds 10 --start latest
node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 25 --seconds 10 --start latest
node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 50 --seconds 10 --start latest
```

The WebSocket harness fails on gaps, duplicates, missing deliveries and bounded timeouts. It measures `createdAt`-to-receipt and fan-out frame throughput, not commit-to-receipt latency or backend resource usage. No live load result is claimed until these commands are run and their output is recorded with host/runtime conditions. See [test strategy](docs/TEST_STRATEGY.md), [load/recovery scenarios](docs/LOAD_AND_RECOVERY.md), [AI evaluation](docs/AI_EVALUATION.md), and [the acceptance matrix](docs/E2E_ACCEPTANCE_MATRIX.md).

## Security

Database credentials and `JWT_SECRET_BASE64` are environment-only. Passwords are hashed, JWTs are validated for signature/issuer/audience/expiry, routes enforce roles, chat and Ask require accounts, and WebSocket origins are allowlisted. The E2E test uses disposable random credentials. CI includes a redacted Gitleaks scan of the checked-out source tree; it is a new, not-yet-run CI gate and does not erase historical GitGuardian findings. See the [security risk register](docs/SECURITY_RISK_REGISTER.md).

## AI behavior and limits

`AI_PROVIDER=none` is the default; it gives deterministic match snapshot answers and rule-based commentary at zero provider usage cost. It should not be described as an LLM response. `AI_PROVIDER=groq` enables the Groq adapter through the application provider port; set `GROQ_API_KEY`, `GROQ_MODEL=openai/gpt-oss-20b` and `GROQ_MODERATION_MODEL=openai/gpt-oss-safeguard-20b`. `AI_PROVIDER=google-genai` remains available with `GEMINI_API_KEY` and `GEMINI_MODEL`. `AI_CHAT_MODERATION_ENABLED=false` is the default; when enabled with a configured provider, deterministic chat checks are followed by the safeguard model's JSON policy decision. A model rejection returns HTTP 422, while provider failure, malformed output or exhausted budget fails closed with 503. App budgets are separate per model and feature: by default, commentary has 10 calls/hour, Ask 5 calls/hour and moderation 20 calls/hour; commentary cannot consume Ask or moderation reservations. Groq's exact account quotas must be checked in Groq Console and are not represented by those app caps. At three-second delivery cadence, 1,200 balls/hour exceed the commentary cap by 120x, so LLM-per-ball coverage is not claimed. No live provider accuracy or latency benchmark is available; see [AI evaluation](docs/AI_EVALUATION.md).

## What was built during the contest window

The [official India AI Open rules](https://acciojob.com/aiopen/rules) say Round 2 work is built solo in the contest window, the repo must be fresh after the brief unlocked on December 21, and the repository history is reviewed. This checkout's earliest commit is December 22, 2026 at 7:08 PM IST. GitHub repository creation was previously verified as December 23, 2026 at 11:53:51 PM IST; a live metadata recheck was unavailable during this audit. That date is after the brief unlock, but participant registration/qualification and exact private-brief alignment still need confirmation. The visible history records foundation, schema, authentication, scoring/simulator, realtime, predictions, chat, AI, frontend, security and QA work across December 22–24. AI coding assistance was used during this project; the participant must personally understand and explain the implementation and their own contribution in the walkthrough.

## Known limitations and submission blockers

- No verified public HTTPS/WSS demo URL, persistent hosted PostgreSQL, uptime monitor, reboot recovery evidence, or service-availability commitment through February 1, 2027, 11:59 PM IST.
- No root `LICENSE` file is present, so the public source does not state a reuse license; choose one only if you intend to grant those terms.
- The operator reports a Cloudflare Workers frontend, Render Free backend and Layerbase PostgreSQL deployment; production was not probed during this audit. The public demo URL is not recorded above.
- KL-015 local backend `clean verify` passed 109 tests with zero failures, errors or skips. Frontend typecheck, ESLint, 10 Vitest tests, 9 Node protocol tests and production build passed. A new GitHub Actions run was not checked.
- A local disposable-database 50-client WebSocket benchmark passed with 250 fan-out frames, zero gaps/duplicates and record-creation-to-receipt p50/p95 of 100/248 ms. 10/25-client runs and CPU/RSS metrics remain unmeasured.
- Service-recreation integration tests verify persistent sequence resumption and no catch-up writes. A full deployed process restart and database outage/recovery drill have not been performed.
- Live Gemini evaluation, caching/cost measurements and non-numeric hallucination rate are not established.
- Manual screen-reader testing, security penetration testing and multi-instance operation remain out of scope/evidence gaps.

## Contest checklist

- [ ] Confirm participant registration/qualification, chosen Full Stack track/level and solo-work eligibility in the participant portal.
- [ ] Compare this project against the exact private Round 2 brief unlocked for the participant; public sample briefs are not proof of alignment.
- [x] Prior security audit verified GitHub repository creation at December 23, 2026, 11:53:51 PM IST, after the December 21 unlock. A live metadata recheck was unavailable in this audit.
- [ ] Publish/verify a public repository and public HTTPS/WSS demo.
- [ ] Submit the repository, live link and short project description by December 26, 2026 at 11:59 PM IST.
- [ ] Keep the demo available through February 1, 2027, 11:59 PM IST (18:29 UTC) and monitor/recover it.
- [ ] Prepare to explain code, tests, tradeoffs, AI-assisted development and where deterministic rules are used instead of AI.

Eligibility and availability are not claimed until the unchecked items have evidence.
