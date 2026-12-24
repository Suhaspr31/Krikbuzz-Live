# KL-011A E2E Acceptance Matrix

Updated 24 December 2026. Frontend and browser outcomes below are based on the user's successful Windows verification. Backend evidence distinguishes the older baseline, the later Codex run with Docker unavailable, and the current Windows rerun, whose result has not yet been supplied.

| Gate | Evidence | Status |
|---|---|---|
| Match bootstrap and DTO contract | Windows `npm run test:protocol`: 9/9. `App.test.tsx` verifies match DTO rendering and error state. | PASS |
| Scoreboard, cricket overs and ball-by-ball | Windows Vitest component suite: 8/8, including score/over notation, live ball updates, connection state and recent deliveries. | PASS |
| Authentication, predictions, leaderboard, chat and Ask the Match | User-reported Windows Playwright Chromium suite: 2/2 before this password-fixture-only change; journey covers signup, login/logout, prediction submission, leaderboard, chat, deterministic Ask, refresh and socket reconnect. Current Codex rerun could not start Docker, so the updated fixture was not rerun here. | PASS (prior Windows run); current rerun BLOCKED |
| Loading and errors | Component test confirms a failed match request replaces loading UI; protocol test covers bootstrap request failure. | PASS |
| Responsive layout and browser accessibility | Windows Playwright mobile viewport; automated axe check reported zero violations. Keyboard/Escape and dialog focus behavior also covered in component tests. | PASS (automated) |
| Frontend lint, typecheck and build | User-reported Windows `npm run lint`, `npm run typecheck`, and `npm run build` all passed. | PASS |
| Frontend automated tests | User-reported Windows results: Vitest 8/8 and Node protocol tests 9/9, 17 total with no failures or skips. | PASS |
| Isolated E2E database and accounts | Harness creates a unique PostgreSQL 17 container with a random database password/JWT secret, dynamic loopback port and no volume; the fan signup password is generated with Node.js `crypto.randomBytes(32)` and base64url encoding, meeting the 12-character minimum. The test does not log credentials, and Playwright trace capture is disabled to avoid persisting form values. It never connects to the developer Compose database. | PASS (source reviewed; Windows E2E passed before this fixture change) |
| Simulator cadence | Earlier Docker-backed evidence passed the bounded scheduled-delivery interval test (two committed records; observed interval sample 224 ms). Latest full Codex run skipped this Testcontainers class. | PASS (prior run); latest backend run NOT RUN |
| Simulator cycle rollover | `SimulatorLeaseIntegrationTest.automaticSimulationContinuesOnNextCycleAfterCompletedCycle` previously passed as part of the focused Testcontainers class (4/4). Latest full Codex run skipped this class. | PASS (prior focused run); latest backend run NOT RUN |
| Backend full regression | Older code baseline: 90/90 passed. Updated code in Codex: 92 discovered, 34 passed, 0 failures, 0 errors, 58 skipped because Docker was inaccessible. The user is rerunning updated code on Docker-enabled Windows; result pending. | NOT RUN (current Windows result pending) |
| GitHub Actions frontend gates | Workflow now runs npm ci, ESLint, typecheck, Vitest + Node protocol tests, production build, Chromium install, and Playwright E2E. Workflow changes have not yet been exercised by a new GitHub Actions run. | NOT RUN (CI run pending) |
| GitHub Actions backend gate | Existing Java 25/Testcontainers verify job is retained and passes UTC explicitly to the forked test JVM. The modified workflow has not yet had a new CI run. | NOT RUN (CI run pending) |
| Secret and artifact review | Only `frontend/.env.example` is tracked among environment files; real `.env`, test-results, Playwright reports, node_modules, target and dist are ignored. E2E credentials are generated at runtime and not logged. No secret values were added in changed files. | PASS (source/config review) |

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
