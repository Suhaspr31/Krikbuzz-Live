# KL-011A E2E Acceptance Matrix

Updated 24 December 2026. Frontend and browser outcomes below are based on the user's successful Windows verification. Backend evidence distinguishes the older baseline, the later Codex run with Docker unavailable, and the current Windows rerun, whose result has not yet been supplied.

| Gate | Evidence | Status |
|---|---|---|
| Match bootstrap and DTO contract | Windows `npm run test:protocol`: 9/9. `App.test.tsx` verifies match DTO rendering and error state. | PASS |
| Scoreboard, cricket overs and ball-by-ball | Windows Vitest component suite: 8/8, including score/over notation, live ball updates, connection state and recent deliveries. | PASS |
| Authentication, predictions, leaderboard, chat and Ask the Match | User-reported Windows Playwright Chromium suite: 2/2 before this password-fixture-only change; journey covers signup, login/logout, prediction submission, leaderboard, chat, deterministic Ask, refresh and socket reconnect. Current Codex rerun could not start Docker, so the updated fixture was not rerun here. | PASS (prior Windows run); current rerun BLOCKED |
| Loading and errors | Component test confirms a failed match request replaces loading UI; protocol test covers bootstrap request failure. | PASS |
| Responsive layout and browser accessibility | User-reported Windows Playwright mobile viewport; automated axe check reported zero violations before latest E2E password/trace changes. Current Playwright attempt failed before tests started because Docker could not start. Keyboard/Escape and dialog focus behavior are covered by passing component tests. | PASS (prior browser run); current E2E BLOCKED |
| Frontend lint, typecheck and build | User-reported Windows `npm run lint`, `npm run typecheck`, and `npm run build` all passed. | PASS |
| Frontend automated tests | User-reported Windows results: Vitest 8/8 and Node protocol tests 9/9, 17 total with no failures or skips. | PASS |
| Isolated E2E database and accounts | Harness creates a unique PostgreSQL 17 container with a random database password/JWT secret, dynamic loopback port and no volume; the fan signup password is generated with Node.js `crypto.randomBytes(32)` and base64url encoding, meeting the 12-character minimum. The test does not log credentials, and Playwright trace capture is disabled to avoid persisting form values. It never connects to the developer Compose database. | PASS (source reviewed; Windows E2E passed before this fixture change) |
| Simulator cadence | Earlier Docker-backed evidence passed the bounded scheduled-delivery interval test (two committed records; observed interval sample 224 ms). Latest full Codex run skipped this Testcontainers class. | PASS (prior run); latest backend run NOT RUN |
| Simulator cycle rollover | `SimulatorLeaseIntegrationTest.automaticSimulationContinuesOnNextCycleAfterCompletedCycle` previously passed as part of the focused Testcontainers class (4/4). Latest full Codex run skipped this class. | PASS (prior focused run); latest backend run NOT RUN |
| Backend full regression | KL-011C `clean verify` with UTC: 95 discovered, 37 passed, 0 failures, 0 errors, 58 skipped because Docker pipe access was denied. Maven reports BUILD SUCCESS, but PostgreSQL integrations did not run. | BLOCKED (58 skipped) |
| GitHub Actions frontend gates | Workflow now runs npm ci, ESLint, typecheck, Vitest + Node protocol tests, production build, Chromium install, and Playwright E2E. Workflow changes have not yet been exercised by a new GitHub Actions run. | NOT RUN (CI run pending) |
| GitHub Actions backend gate | Existing Java 25/Testcontainers verify job is retained and passes UTC explicitly to the forked test JVM. The modified workflow has not yet had a new CI run. | NOT RUN (CI run pending) |
| Secret and artifact review | Only `frontend/.env.example` is tracked among environment files; root `.env` exists locally but is ignored and was not read/changed. Generated E2E data, reports, node_modules, target and dist are ignored. Gitleaks CI job is configured but not run yet. | PASS (source/config review); CI scanner NOT RUN |

## KL-011C readiness evidence

| Category | Evidence | Result |
|---|---|---|
| Auth/JWT | New malformed-token assertion plus existing expired/tampered, auth-required and role checks. The `AuthIntegrationTest` class's 7 tests skipped in this environment because it requires PostgreSQL. | NOT EXECUTED (7 skipped) |
| Prediction/chat/realtime concurrency | Existing tests cover cross-user prediction reads, cutoff race, concurrent/idempotent settlement, leaderboard totals, repeated-message moderation, role-protected writes, WebSocket origin/cursor checks and replay. Their Testcontainers classes were skipped in the latest run. | NOT EXECUTED in latest run |
| AI no-key evaluation | `AiEvaluationTest` 2/2, `AiSafetyTest` 9/9, `DeterministicAiTest` 2/2. Corpus includes score, wickets/overs, last-over, missing player/venue/target, unsupported winner prediction, prompt injection, provider rejection and fallback commentary cases. | PASS (mock/no-key); live Gemini NOT RUN |
| WebSocket harness | `node --test tools/websocket-load-test.test.mjs`: 6/6. 10/25/50 real-client scenarios are documented but not run. | PASS (harness); live load NOT RUN |
| App/DB recovery | No verified process-restart or DB outage/recovery scenario; instructions are in `docs/LOAD_AND_RECOVERY.md`. | NOT RUN |
| Public demo | No public HTTPS/WSS URL, persistent hosting or external uptime evidence. | FAIL / BLOCKER |
| Contest repository metadata | First commit is Dec 22 after the Dec 21 brief unlock, but the actual GitHub `created_at` and current public visibility could not be checked due API connectivity. Participant registration/track eligibility is also external. | CONDITIONAL / UNVERIFIED |
| Contest brief alignment | The participant's private unlocked Round 2 brief was not supplied. Public pages explain build rules but do not prove this cricket product matches that account's assigned prompt. | UNVERIFIED / HIGH PRIORITY |

Latest backend counts: `clean verify` — 95 total, 37 passed, 0 failed, 0 errors, 58 skipped. Focused AI/Auth run — 20 total, 13 passed, 0 failed, 0 errors, 7 skipped. Skips are Testcontainers tests after Docker named-pipe access was denied. Latest frontend checks passed; current Playwright run did not reach test execution.

## Release decision

Frontend and browser acceptance gates are **PASS** based on the supplied Windows results. Overall KL-011A is **not yet release-ready**: updated backend `clean verify` must finish on Docker-enabled Windows with zero skipped tests, and the revised CI workflow must complete successfully. No release or deployment action is authorized by this QA result. Manual screen-reader/assistive-technology review remains a documented accessibility limitation.

## Commands

From `frontend`:

```powershell
npm ci
npm run lint
npm run typecheck
npm test
npm run build
npm run test:e2e
```

From `backend`:

```powershell
.\mvnw.cmd "-DargLine=-Duser.timezone=UTC" clean verify
```

The E2E harness starts and removes only its own disposable PostgreSQL container. It does not attach a volume and does not reset, migrate or delete the persistent development database.
