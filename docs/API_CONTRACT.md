# API Contract

All endpoints below are required names and remain unchanged. Base path `/api`; JSON UTF-8. Protected routes use `Authorization: Bearer <token>`. Exact optional response fields are proposals. Consistent errors: `{timestamp,status,code,message,path,correlationId}`.

## REST

| Method/path | Auth | Contract |
|---|---|---|
| `GET /api/health` | public | `200 {"status":"ok"}`; liveness only. |
| `POST /api/auth/signup` | public | Body `{email,password,name}`. `201 {token,user:{id,email,name,role}}`; duplicate email `409`, invalid input `400`. Role is assigned server-side as FAN. |
| `POST /api/auth/login` | public | Body `{email,password}`. `200 {token,user:{id,email,name,role}}`; invalid credentials `401`. |
| `GET /api/matches` | public, read-only | `200 [{id,status,homeTeam,awayTeam,cycle,innings,runs,wickets,overs,balls,runRate,striker,nonStriker}]`; empty array valid. |
| `GET /api/matches/{id}` | public, read-only | One match summary with the same fields as the list. `404` unknown match. |
| `GET /api/matches/{id}/balls?since={seq}&limit={n}` | public, read-only | `200 {balls:[BallEvent...],nextSince,hasMore}` strictly increasing `seq > since`; defaults are since 0 and limit 250; limit is 1–1000. `404` unknown match. |
| `POST /api/matches/{id}/predictions` | FAN | Body `{cycle?,innings,over,bucket}`. `cycle` is optional for compatibility and, if present, must match the current cycle. `bucket` is exactly `0-5`, `6-10`, or `11+`. `201 {id,matchId,cycle,innings,over,bucket,createdAt,state,points,actualBucket}`; new predictions have `state:"OPEN"` and null points/result. `409` duplicate, stale cycle, wrong/currently completed innings, or target over already started. |
| `GET /api/matches/{id}/predictions/me` | FAN | `200` array of only the caller's predictions, including cycle, state, actual bucket and points after settlement. |
| `GET /api/matches/{id}/leaderboard?page=0&size=50` | FAN/ADMIN | `200 {matchId,page,size,totalEntries,entries:[{rank,userId,name,points,predictionCount,settledCount,correctPredictions,accuracyPercent}]}`; page size is 1–100. |
| `GET /api/matches/{id}/leaderboard/me` | FAN/ADMIN | Caller-only rank and totals; rank and accuracy are null before the caller has a ranked prediction. |
| `POST /api/matches/{id}/chat` | fan | Body `{text}`. `201 {id,userId,name,text,createdAt}` accepted; `422` abusive/uncertain moderation rejection; `429` over five messages in rolling 10 seconds. |
| `POST /api/matches/{id}/ask` | fan | Body `{question}`. `200 {answer}`; unsupported facts receive a clear refusal, not invented figures. `503` if no usable answer service. |
| `POST /api/matches/{id}/simulate` | admin | Performs one deterministic demo delivery and returns the persisted ball event (`200`). `401` anonymous, `403` non-admin, `404` unknown match. |

### Authentication examples

Signup request:

```json
{"email":"fan@example.com","password":"StrongPassword123!","name":"Cricket Fan"}
```

Signup response (`201`; login returns the same response with `200`):

```json
{"token":"<signed short-lived JWT>","user":{"id":"<uuid>","email":"fan@example.com","name":"Cricket Fan","role":"FAN"}}
```

Login request is `{"email":"fan@example.com","password":"StrongPassword123!"}`. Invalid credentials return `401` with the same generic detail whether the email exists or not. Invalid request fields return `400`; duplicate normalized email returns `409`.

Ball event: `{seq,matchId,cycle,innings,over,ball,batterRuns,wideRuns,noBallRuns,byeRuns,legByeRuns,totalRuns,legal,wicket,dismissal,inningsRuns,wickets,legalBalls}`. `seq` is increasing per match; score fields are post-delivery snapshots. Overs are zero-based and `ball` is the physical delivery ordinal within the over, including illegal deliveries.

KL-005 supports a two-innings, 20-over demo cycle. Wide and no-ball each add their configured penalty (one in generated demo events) and do not advance legal balls. Byes and leg-byes count as team runs and rotate strike on odd runs. Strike changes at the end of each six legal balls. Supported dismissals are bowled, caught, LBW, run out, stumped, and hit wicket; wide dismissal supports run out/stumping, no-ball supports run out. The automated demo simulator uses deterministic generated outcomes and a database lease, configured by `DEMO_SIMULATOR_ENABLED` and `DEMO_SIMULATOR_INTERVAL_MS` (100–3000 ms, default 1500). It seeds the public `demo` match. This foundation does not implement player batting/bowling statistics or adjudicate all Laws of Cricket edge cases.

### Prediction rules

The implemented policy follows SRS M4: predict the total team runs in one target over as `0-5`, `6-10`, or `11+`. Exact bucket earns 10 points, an adjacent bucket earns 3, and a non-adjacent wrong bucket earns 0; points never go negative. The delivery ledger's `total_runs` is authoritative and includes batter runs and all persisted extras, including wides and no-balls. Six legal deliveries complete a normal over; illegal deliveries do not count toward those six.

Submissions are immutable. The authenticated FAN identity comes from the JWT subject; client-supplied identity is ignored. The server resolves the current cycle and innings. Submission and scoring both take a PostgreSQL write lock on the match row. After acquiring it, submission checks the cycle/innings and committed delivery ledger. If submission wins the lock first, it commits before scoring; if scoring wins first, a committed delivery in the target over makes submission conflict with `409`. A unique database constraint remains the final duplicate guard.

Prediction state is `OPEN`, `SETTLED`, or `VOID`. A normally completed over settles after six legal deliveries. If an innings ends early, a started partial final over settles using runs recorded so far; open predictions for later overs that never began become `VOID` and receive no award. Settlement inserts one durable `prediction_award` and changes state in the same transaction as scoring. A startup reconciliation scans open predictions and completes ledger-determinable settlements; the unique award constraint prevents double points.

Leaderboard points are sums from `prediction_award`. Accuracy means exact bucket matches divided by settled predictions; adjacent 3-point results are not counted as exact. Stable ranking is points descending, earliest positive-point award time ascending (nulls last), then UUID ascending. Leaderboard endpoints require FAN or ADMIN authentication; private prediction reads return only the JWT subject's records. Prediction and leaderboard notifications are deferred because public ball sequence ordering does not currently support unrelated event types; REST remains authoritative.

## WebSocket

Native WebSocket endpoint: `ws://localhost:8080/ws?matchId=demo&since=0` (use `wss` behind TLS). `matchId` is required; `since` is an optional nonnegative integer and is exclusive. Future cursors, malformed cursors, unknown query parameters, and token-like query parameters are rejected. Unknown match returns HTTP 404; invalid parameters return HTTP 400; disallowed browser origin returns HTTP 403. No JWT is needed for public read-only match events, and URL credentials are never accepted.

Each text frame is one UTF-8 JSON event: `{type:"ball",matchId,seq,cycle,innings,over,ball,batterRuns,wideRuns,noBallRuns,byeRuns,legByeRuns,totalRuns,legal,wicket,dismissal,inningsRuns,wickets,legalBalls,createdAt}`. `createdAt` is the persisted delivery row creation timestamp, which is written before commit; it is useful for a record-time-to-receipt estimate, not an exact transaction-commit timestamp. Fields match the REST ball DTO plus the event type and timestamp.

On connection the server registers the client in a buffering state before reading the committed high-water sequence. It replays durable delivery rows from `since` through that boundary in bounded pages, then drains buffered live events above the boundary. Sequence checks deduplicate overlap and close on any missing sequence rather than silently skipping it. The client stores its last fully processed sequence and reconnects with that cursor; delivery is at least once at the socket boundary, so clients deduplicate by `(matchId,seq)`.

Close codes: `1000` normal closure; `1008` unsupported inbound commands or policy violation; `1009` message-size violation; `1011` send/replay failure; `1012` service restart/replay worker unavailable; `1013` bounded queue/backlog overflow. For retryable closes, reconnect with the last processed cursor. The server accepts no client messages (chat is not part of this milestone). Text/binary input is limited to 4 KiB/1 KiB and the endpoint has a 120-second idle timeout. Browser origins come from `WEBSOCKET_ALLOWED_ORIGINS`, falling back to `CORS_ALLOWED_ORIGINS`; no wildcard default is used.

The outbox poller reads committed unpublished rows in bounded, ordered batches, queues each event to bounded per-client buffers, and marks the row relayed only after local enqueue. If no spectators are connected, the outbox may be marked relayed because reconnect replay reads the durable delivery ledger, not the relay marker. A relay crash can cause duplicate enqueue; sequence deduplication makes this safe. The in-memory fan-out and poller are a **single-application-instance MVP**. Multiple application instances need a shared broker or equivalent fan-out before they can claim complete delivery to clients on every node.

## Local realtime and load checks

Start the backend with `DEMO_SIMULATOR_ENABLED=true` (default), `OUTBOX_DISPATCHER_ENABLED=true` (default), and an explicit `WEBSOCKET_ALLOWED_ORIGINS` list for browser deployments. From a second Windows PowerShell window, connect using a browser dev console:

```javascript
const ws = new WebSocket("ws://localhost:8080/ws?matchId=demo&since=0");
ws.onmessage = event => console.log(JSON.parse(event.data));
```

Reconnect using the greatest sequence fully applied by the client, for example `/ws?matchId=demo&since=42`. For the Node 22+ 50-spectator test, run `node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 50 --seconds 10 --start latest` from the repository root. `latest` subscribes from the current REST cursor; use `--start historical` for explicit replay from sequence zero. It checks fan-out, gaps, duplicates, and reconnect replay with bounded waits and prints failure diagnostics. It reports p50/p95 delivery-row-created-at-to-client receipt estimates only from received events. Those estimates are not exact commit-to-client latency; run on the same local host and report the environment. No performance result is claimed until this tool is actually run.

## Security and validation

Authentication uses short-lived HS256 bearer JWTs. Required claims: `iss`, `aud`, `sub` (user UUID), `iat`, `exp`, and `role`; signature, issuer, audience, and expiry are validated. Database role is read for each authenticated request, so role changes take effect before token expiry. The signing key comes from Base64 `JWT_SECRET_BASE64`, must decode to at least 32 random bytes, and has no source/default fallback. Signup always returns FAN. Admin bootstrap is disabled unless explicitly enabled with operator-supplied email/password environment variables.

Use TLS in public deployment. `GET /api/health`, `POST /api/auth/signup`, `POST /api/auth/login`, and read-only `GET /api/matches/**` are public; all other application requests require Bearer authentication, with `POST /api/matches/{id}/simulate` requiring ADMIN. CORS origins come from `CORS_ALLOWED_ORIGINS` (local default is `http://localhost:5173`). CSRF is disabled only because the API is stateless and authenticates with explicit Bearer headers, not ambient cookies. Bound request sizes and never return password hashes or secrets.
