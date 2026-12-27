# API Contract

Base path is `/api`; requests and responses use JSON UTF-8. Protected routes use `Authorization: Bearer <token>`. Response shapes below reflect controller DTOs and exception handlers. Error bodies are Spring `ProblemDetail` for auth/chat/AI exceptions and a small `{error}` body for match-controller argument/not-found errors; do not assume one universal error schema.

## REST

| Method/path | Auth | Contract |
|---|---|---|
| `GET /api/health` | public | `200 {"status":"ok"}`; liveness only. |
| `POST /api/auth/signup` | public | Body `{email,password,name}`. `201 {token,user:{id,email,name,role}}`; duplicate email `409`, invalid input `400`. Role is assigned server-side as FAN. |
| `POST /api/auth/login` | public | Body `{email,password}`. `200 {token,user:{id,email,name,role}}`; invalid credentials `401`. |
| `GET /api/matches` | public, read-only | `200 [{id,status,homeTeam,awayTeam,cycle,innings,runs,wickets,overs,balls,runRate,striker,nonStriker,latestSeq}]`; empty array valid. `latestSeq` is the durable match-local delivery cursor. |
| `GET /api/matches/{id}` | public, read-only | One match summary with the same fields as the list. `404` unknown match. |
| `GET /api/matches/{id}/balls?since={seq}&limit={n}` | public, read-only | `200 {balls:[BallEvent...],nextSince,hasMore}` strictly increasing `seq > since`; defaults are since 0 and limit 250; limit is 1–1000. `404` unknown match. |
| `POST /api/matches/{id}/predictions` | FAN | Body `{cycle?,innings,over,bucket}`. `cycle` is optional for compatibility and, if present, must match the current cycle. `bucket` is exactly `0-5`, `6-10`, or `11+`. `201 {id,matchId,cycle,innings,over,bucket,createdAt,state,points,actualBucket}`; new predictions have `state:"OPEN"` and null points/result. `409` duplicate, stale cycle, wrong/currently completed innings, or target over already started. |
| `GET /api/matches/{id}/predictions/me` | FAN | `200` array of only the caller's predictions, including cycle, state, actual bucket and points after settlement. |
| `GET /api/matches/{id}/leaderboard?page=0&size=50` | FAN/ADMIN | `200 {matchId,page,size,totalEntries,entries:[{rank,userId,name,points,predictionCount,settledCount,correctPredictions,accuracyPercent}]}`; page size is 1–100. |
| `GET /api/matches/{id}/leaderboard/me` | FAN/ADMIN | Caller-only rank and totals; rank and accuracy are null before the caller has a ranked prediction. |
| `POST /api/matches/{id}/chat` | FAN/ADMIN | Body `{text}`. `201 {type,id,matchId,chatSeq,sender,text,createdAt}`; `400` invalid/oversized text, `401` anonymous, `403` other role, `404` unknown match, `422` deterministic or valid AI moderation rejection, `503` when enabled mandatory AI moderation is unavailable/invalid, and `429` over five attempts in a rolling 10 seconds with `Retry-After`. Sender identity comes only from JWT. |
| `GET /api/matches/{id}/chat?limit=50&before={chatSeq}` | public, read-only | `200 {matchId,limit,messages:[{type,id,matchId,chatSeq,sender,text,createdAt}],nextCursor}`; newest first, limit 1–100, `before` is exclusive. `404` unknown match, `400` invalid cursor/page size. |
| `POST /api/matches/{id}/ask` | FAN/ADMIN | Body `{question}`. `200 {answer,matchId,snapshotSeq,snapshotAt,source,limitations}`; `source` distinguishes `DETERMINISTIC`, `AI`, and `FALLBACK`. Unsupported facts receive a clear refusal, not invented figures. Invalid question `400`, unknown match `404`, per-user Ask limit `429` with `Retry-After`; provider failure returns a fallback answer with `200`. |
| `POST /api/matches/{id}/simulate` | ADMIN | Performs one deterministic demo delivery and returns the persisted ball event (`200`). `401` anonymous, `403` non-admin, `404` unknown match. |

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

The demo supports two innings per 20-over cycle. Wide and no-ball each add their configured penalty (one in generated demo events) and do not advance legal balls. Byes and leg-byes count as team runs and rotate strike on odd runs. Strike changes at the end of each six legal balls. Supported dismissals are bowled, caught, LBW, run out, stumped, and hit wicket; wide dismissal supports run out/stumping, no-ball supports run out. The automated demo simulator uses deterministic generated outcomes and a database lease, configured by `DEMO_SIMULATOR_ENABLED` and `DEMO_SIMULATOR_INTERVAL_MS` (100–3000 ms, default 3000). It seeds the public `demo` match. This foundation does not implement player batting/bowling statistics or adjudicate all Laws of Cricket edge cases.

### Prediction rules

The implemented policy follows SRS M4: predict the total team runs in one target over as `0-5`, `6-10`, or `11+`. Exact bucket earns 10 points, an adjacent bucket earns 3, and a non-adjacent wrong bucket earns 0; points never go negative. The delivery ledger's `total_runs` is authoritative and includes batter runs and all persisted extras, including wides and no-balls. Six legal deliveries complete a normal over; illegal deliveries do not count toward those six.

Submissions are immutable. The authenticated FAN identity comes from the JWT subject; client-supplied identity is ignored. The server resolves the current cycle and innings. Submission and scoring both take a PostgreSQL write lock on the match row. After acquiring it, submission checks the cycle/innings and committed delivery ledger. If submission wins the lock first, it commits before scoring; if scoring wins first, a committed delivery in the target over makes submission conflict with `409`. A unique database constraint remains the final duplicate guard.

Prediction state is `OPEN`, `SETTLED`, or `VOID`. A normally completed over settles after six legal deliveries. If an innings ends early, a started partial final over settles using runs recorded so far; open predictions for later overs that never began become `VOID` and receive no award. Settlement inserts one durable `prediction_award` and changes state in the same transaction as scoring. A startup reconciliation scans open predictions and completes ledger-determinable settlements; the unique award constraint prevents double points.

Leaderboard points are sums from `prediction_award`. Accuracy means exact bucket matches divided by settled predictions; adjacent 3-point results are not counted as exact. Stable ranking is points descending, earliest positive-point award time ascending (nulls last), then UUID ascending. Leaderboard endpoints require FAN or ADMIN authentication; private prediction reads return only the JWT subject's records. Prediction and leaderboard notifications are deferred because public ball sequence ordering does not currently support unrelated event types; REST remains authoritative.

## WebSocket

Native WebSocket endpoint: `ws://localhost:8080/ws?matchId=demo&since=0` (use `wss` behind TLS). `matchId` is required; `since` is an optional nonnegative integer and is exclusive. Future cursors, malformed cursors, unknown query parameters, and token-like query parameters are rejected. Unknown match returns HTTP 404; invalid parameters return HTTP 400; disallowed browser origin returns HTTP 403. No JWT is needed for public read-only match events, and URL credentials are never accepted.

Each text frame is one UTF-8 JSON event: `{type:"ball",matchId,seq,cycle,innings,over,ball,batterRuns,wideRuns,noBallRuns,byeRuns,legByeRuns,totalRuns,legal,wicket,dismissal,inningsRuns,wickets,legalBalls,createdAt}`. `createdAt` is the persisted delivery row creation timestamp, which is written before commit; it is useful for a record-time-to-receipt estimate, not an exact transaction-commit timestamp. Fields match the REST ball DTO plus the event type and timestamp.

On connection the server registers the client in a buffering state before reading the committed high-water sequence. It replays durable delivery rows from `since` through that boundary in bounded pages, then drains buffered live events above the boundary. Sequence checks deduplicate overlap and close on any missing sequence rather than silently skipping it. The client stores its last fully processed sequence and reconnects with that cursor; delivery is at least once at the socket boundary, so clients deduplicate by `(matchId,seq)`.

Close codes: `1000` normal closure; `1008` unsupported inbound commands or policy violation; `1009` message-size violation; `1011` send/replay failure; `1012` service restart/replay worker unavailable; `1013` bounded queue/backlog overflow. For retryable ball-socket closes, reconnect with the last processed ball cursor. The `/ws` server accepts no client messages. Text/binary input is limited to 4 KiB/1 KiB and the endpoint has a 120-second idle timeout. Browser origins come from `WEBSOCKET_ALLOWED_ORIGINS`, falling back to `CORS_ALLOWED_ORIGINS`; no wildcard default is used. Chat has a separate read-only `/ws/chat` endpoint and cursor described below.

The outbox poller reads committed unpublished rows in bounded, ordered batches, queues each event to bounded per-client buffers, and marks the row relayed only after local enqueue. If no spectators are connected, the outbox may be marked relayed because reconnect replay reads the durable delivery ledger, not the relay marker. A relay crash can cause duplicate enqueue; sequence deduplication makes this safe. The in-memory fan-out and poller are a **single-application-instance MVP**. Multiple application instances need a shared broker or equivalent fan-out before they can claim complete delivery to clients on every node.

## Chat

Authenticated FAN or ADMIN sends plain text with `POST /api/matches/demo/chat`:

```http
Authorization: Bearer <short-lived JWT>
Content-Type: application/json
```

```json
{"text":"Great over, well bowled!"}
```

```json
{"type":"chat","id":"<database-generated UUID>","matchId":"demo","chatSeq":18,"sender":"Cricket Fan","text":"Great over, well bowled!","createdAt":"2026-12-23T09:00:00Z"}
```

The server uses the JWT subject for `user_id`; submitted `userId`, `sender`, or `displayName` fields are ignored. Text is NFC-normalized, surrounding whitespace is removed, internal Unicode whitespace is collapsed, non-whitespace control characters and malformed surrogate values are rejected, and the normalized message is limited to 500 Unicode code points. It is returned as untrusted plain text; clients must render it as text and escape it in HTML contexts.

The free deterministic moderation baseline rejects a configured `CHAT_BLOCKED_TERMS` term, more than two links, or the same normalized message from the same user and match within 30 seconds. Rejections return 422 and are not stored or broadcast. Accepted rows use `moderation_status=APPROVED`. KL-009 does not add semantic AI moderation: this baseline cannot reliably recognize nuanced harassment, hate speech, threats, or context, and the SRS M5 AI-moderation requirement remains open.

## KL-009 AI routes

`GET /api/matches/{matchId}/commentary?before={seq}&limit={n}` is public and returns persisted commentary in reverse sequence order, bounded to 1–100 rows (default 50). `before` is exclusive. Each item includes source delivery sequence/cycle/innings/over/ball, `PENDING` or `READY`, nullable text while pending, `source` (`AI` or `FALLBACK`), and delivery creation timestamp. `nextCursor` is the last returned delivery sequence when another page may be available. Commentary is not sent over the ball WebSocket; clients can use its delivery sequence beside existing ball events.

`POST /api/matches/{matchId}/ask` requires a FAN or ADMIN bearer token. Request: `{"question":"What happened in the last over?"}`. Questions are limited to 300 characters; each user may make 10 requests per rolling minute by default (429 with `Retry-After`). Response: `{"answer":"The last over included ...","matchId":"demo","snapshotSequence":42,"snapshotAt":"2026-12-22T10:00:00Z","source":"DETERMINISTIC","limitations":[]}`. `source` is `DETERMINISTIC`, `AI`, or `FALLBACK`. Missing matches return 404; invalid questions return 400. Unsupported facts return an explicit limitation or unavailable answer. Provider responses are checked for size, markup and numeric grounding; rejected results are never presented as facts. The default `AI_PROVIDER=none` still serves deterministic answers and fallback commentary without external requests.

The optional AI service uses Spring AI 2.1.1 for Google GenAI and the application `AiProvider` port with Groq's OpenAI-compatible API. Google GenAI is selected by `AI_PROVIDER=google-genai`; Groq uses `AI_PROVIDER=groq`, `GROQ_API_KEY`, `GROQ_MODEL=openai/gpt-oss-20b`, and `GROQ_MODERATION_MODEL=openai/gpt-oss-safeguard-20b`. The operator's current Groq model-list response included these IDs plus `openai/gpt-oss-120b`; the safeguard model is reserved for chat moderation. `AI_PROVIDER=none` remains the default. `AI_CHAT_MODERATION_ENABLED=false` is the default. With it enabled, deterministic chat checks are followed by the safeguard model JSON policy decision; violation returns 422. Provider absence, quota/429, timeout, invalid output or outage returns 503 and does not persist/broadcast the message. On Groq 429, the provider's `Retry-After` is honored for that model (bounded to one hour), without an immediate retry. Do not enable it unless provider content handling and current organization quota are acceptable. Provider work uses separate bounded purpose workers and per-model counters/cooldowns. Defaults reserve 10 calls/hour for commentary, 5 for Ask, and 20 for moderation, with a 20/hour cap per model. At a three-second ball cadence this cannot supply LLM commentary on every ball; fallback commentary remains explicit.

## KL-010 client behavior

The React client uses the public match summary's `latestSeq` to request the most recent 100 delivery sequence range, then connects to `/ws?matchId={id}&since={latestSeq}`. This avoids replaying the entire persistent ledger just to establish a live cursor. The match summary field is additive and does not alter existing clients. Chat starts with the public REST history cursor and reconnects `/ws/chat` from the last processed `chatSeq`. Both sockets are read-only; authenticated posts continue over REST.

The server permits five structurally valid send attempts per authenticated user per rolling ten seconds. A sixth receives 429 and a `Retry-After` header. The limiter is an in-process bounded LRU window for up to 10,000 users, with idle expiration; it does not coordinate across application instances. No user identity or token is included in public chat messages.

History pages are ordered by the match-local `chatSeq` descending. `nextCursor` is the sequence of the oldest returned item when an older page exists; send it as the next exclusive `before` value. Pagination therefore does not depend on timestamp precision or UUID ordering. `GET` is public and filters by match in every query.

Chat uses a separate endpoint: `ws://localhost:8080/ws/chat?matchId=demo&since=17`. A connection without `since` starts live at the database high-water mark; a reconnect supplies the last fully processed `chatSeq`. Frames are `{type:"chat",id,matchId,chatSeq,sender,text,createdAt}`. The endpoint is read-only, uses the same explicit origin allowlist as `/ws`, rejects unknown or token-like query parameters, and does not accept JWTs in URLs. A register-buffer-replay handoff replays `since < chatSeq <= boundary` and then drains ordered buffered messages above the boundary. Replay is capped at 128 messages. A larger backlog or a slow consumer is closed with 1013; the client fetches REST history and reconnects from the latest applied cursor. Chat shares the existing bounded sender executor but does not share ball events, cursors, or outbox rows.

`chat_match_cursor` allocates a per-match sequence under a PostgreSQL row lock. The durable `last_published_seq` and an after-commit listener serialize event publication by sequence. A rolled-back chat write consumes neither sequence nor public event. Publication queues messages to bounded local client buffers; a later reconnect can always recover committed messages from REST. This guarantee is for one application instance. Multi-instance fan-out requires a shared broker and distributed rate limiting.

## Local realtime and load checks

Start the backend with `DEMO_SIMULATOR_ENABLED=true` (default), `OUTBOX_DISPATCHER_ENABLED=true` (default), and an explicit `WEBSOCKET_ALLOWED_ORIGINS` list for browser deployments. From a second Windows PowerShell window, connect using a browser dev console:

```javascript
const ws = new WebSocket("ws://localhost:8080/ws?matchId=demo&since=0");
ws.onmessage = event => console.log(JSON.parse(event.data));
```

Reconnect using the greatest sequence fully applied by the client, for example `/ws?matchId=demo&since=42`. For the Node 22+ 50-spectator test, run `node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 50 --seconds 10 --start latest` from the repository root. `latest` subscribes from the current REST cursor; use `--start historical` for explicit replay from sequence zero. It checks fan-out, gaps, duplicates, and reconnect replay with bounded waits and prints failure diagnostics. It reports p50/p95 delivery-row-created-at-to-client receipt estimates only from received events. Those estimates are not exact commit-to-client latency; run on the same local host and report the environment. No performance result is claimed until this tool is actually run.

## Security and validation

Authentication uses short-lived HS256 bearer JWTs. Required claims: `iss`, `aud`, `sub` (user UUID), `iat`, `exp`, and `role`; signature, issuer, audience, and expiry are validated. Database role is read for each authenticated request, so role changes take effect before token expiry. The signing key comes from Base64 `JWT_SECRET_BASE64`, must decode to at least 32 random bytes, and has no source/default fallback. Signup always returns FAN. Admin bootstrap is disabled unless explicitly enabled with operator-supplied email/password environment variables.

Use TLS in public deployment. `GET /api/health`, `POST /api/auth/signup`, `POST /api/auth/login`, read-only match and chat history, and the read-only `/ws` and `/ws/chat` subscriptions are public. Chat sends require FAN or ADMIN Bearer authentication; `POST /api/matches/{id}/simulate` requires ADMIN; remaining application requests require Bearer authentication. CORS origins come from `CORS_ALLOWED_ORIGINS` (local default is `http://localhost:5173`). CSRF is disabled only because the API is stateless and authenticates with explicit Bearer headers, not ambient cookies. Chat text is limited to 500 Unicode code points and realtime sessions, queues, replay and serialized event size are bounded. Never return password hashes or secrets.
