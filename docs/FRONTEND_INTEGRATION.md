# KL-010 Frontend Integration

## Architecture

The frontend is a React 19 and strict TypeScript Vite app. `src/api/client.ts` is the typed REST boundary and normalizes safe HTTP errors. `src/realtime/protocol.mjs` validates frames and centralizes sequence handling; the TS hooks own socket lifecycle and bounded UI state. A single tabbed match centre avoids separate route transitions and duplicate subscriptions. TanStack Query and React Router were not added: there is one match workspace, a small API surface, and the runtime registry was unreachable during this milestone. Requests and subscriptions are controlled by feature components and cleaned up on unmount.

## UI sections

- Match centre: demo match selector, score, innings/cycle, over, run rate, recent deliveries and commentary.
- Predictions: one server-authorized bucket choice for an unopened over, acknowledgement state and settlement result.
- Leaderboard: server ranking and current-user totals; refreshes every 30 seconds only while the panel is mounted and page visible.
- Fan chat: public cursor history, server-confirmed authenticated posts, moderation/rate-limit errors and separate WebSocket replay.
- Ask: authenticated questions, supported deterministic suggestions, source and snapshot metadata.
- Account: login, registration and logout. JWT remains in React memory, is sent only as an Authorization header, and is cleared on logout/401. Reloading requires signing in again; there is no refresh endpoint.

## Realtime behavior

`latestSeq` on the public match summary lets the UI fetch only the last 100 delivery sequence range and connect with `/ws?matchId={id}&since={latestSeq}`. The client validates each event, ignores duplicates, refuses gaps and stale cycles, and repairs a gap from the durable REST ball ledger before resuming. It reconnects with capped exponential backoff plus jitter. Only the latest 100 events remain in memory. No timer polls the scoreboard.

Chat has its own `chatSeq` cursor. It loads 50 newest messages, sorts by sequence, opens `/ws/chat` from that cursor, and deduplicates replay and REST acknowledgements. Slow-replay closures trigger up to four public history pages before reconnect. The chat list auto-scrolls only when the reader was already at the bottom.

## Configuration and local run

For a new local database, initialize the ignored root `.env` using `./tools/setup-local-env.ps1`; existing database volumes require the role-password handling documented in the README. Copy `frontend/.env.example` to `frontend/.env` only if you need to change the Vite proxy target or API origin. Leave `VITE_API_BASE_URL` and `VITE_WS_BASE_URL` blank to use the Vite dev proxy. Never place backend JWT or Gemini credentials in a `VITE_` variable. Backend CORS and WebSocket origin defaults include `http://localhost:5173`.

From the repository root, start PostgreSQL, then start the backend and frontend in separate terminals:

```powershell
docker compose --env-file .env -f infra/docker-compose.yml up -d
cd backend
Get-Content ..\.env | ForEach-Object {
  if ($_ -match '^([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process')
  }
}
.\mvnw.cmd spring-boot:run
```

```powershell
cd frontend
npm ci
npm run dev
```

Open `http://localhost:5173`. The demo simulator is enabled by default and emits a delivery every 1500 ms. If a local environment overrides it off, set `DEMO_SIMULATOR_ENABLED=true`; `DEMO_SIMULATOR_INTERVAL_MS` can be set from 100 to 3000. This development setting does not change production defaults. Set `AI_PROVIDER=none` for deterministic no-key commentary and Ask answers. No model key is used from the browser.

## Validation and limits

`npm run build` and `npm run lint` perform strict TypeScript checks; `npm run test -- --run` uses Node's built-in test runner for bootstrap and realtime protocol behavior. Component test libraries were not added because registry DNS was unavailable, so there is no React Testing Library coverage. A manual browser smoke check confirmed the match summary, recent deliveries, commentary, live sequence progression and favicon; automated browser E2E remains for KL-011. The scoreboard needs an initial match-summary plus recent-delivery fetch, then uses WebSocket only. Leaderboard is REST-refreshed at 30 seconds while visible; there is no settlement notification event. Multi-instance sockets and chat remain subject to backend single-instance limits.

KL-011 remains responsible for deployment, TLS/API origin configuration, end-to-end browser journeys and production monitoring.
