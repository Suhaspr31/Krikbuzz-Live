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
| `POST /api/matches/{id}/predictions` | fan | Body `{innings,over,bucket}` where bucket is exactly `0-5`, `6-10`, or `11+`. `201 {id,innings,over,bucket,createdAt}`. `409` duplicate or locked over. |
| `GET /api/matches/{id}/leaderboard` | fan/admin | `200 {entries:[{rank,userId,name,points}]}` deterministic order. |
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

## WebSocket

Connect `wss://host/ws?matchId={id}&since={lastAppliedSeq}`. Match-ball subscriptions may be public. Privileged operations still require server-verified authentication. Never put JWTs in query parameters. Origin allowlist required. Server sends each delivery as the same `BallEvent` JSON with `type:"ball"` and strictly increasing `seq`.

On reconnect, client supplies last fully applied sequence. Server replays all committed events with greater sequence, then transitions to live without gaps. Client ignores `seq <= lastAppliedSeq`, applies only next sequence; on a detected gap it pauses application and fetches REST history, or reconnects from last contiguous cursor. If replay buffer cannot be maintained, close with retryable policy code and let client retry. Heartbeat/ping, idle timeout, authorization failure and close codes are implementation details to define in KL-002. No chat WS contract is required by current scope.

## Security and validation

Authentication uses short-lived HS256 bearer JWTs. Required claims: `iss`, `aud`, `sub` (user UUID), `iat`, `exp`, and `role`; signature, issuer, audience, and expiry are validated. Database role is read for each authenticated request, so role changes take effect before token expiry. The signing key comes from Base64 `JWT_SECRET_BASE64`, must decode to at least 32 random bytes, and has no source/default fallback. Signup always returns FAN. Admin bootstrap is disabled unless explicitly enabled with operator-supplied email/password environment variables.

Use TLS in public deployment. `GET /api/health`, `POST /api/auth/signup`, `POST /api/auth/login`, and read-only `GET /api/matches/**` are public; all other application requests require Bearer authentication, with `POST /api/matches/{id}/simulate` requiring ADMIN. CORS origins come from `CORS_ALLOWED_ORIGINS` (local default is `http://localhost:5173`). CSRF is disabled only because the API is stateless and authenticates with explicit Bearer headers, not ambient cookies. Bound request sizes and never return password hashes or secrets.
