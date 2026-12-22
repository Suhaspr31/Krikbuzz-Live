# API Contract

All endpoints below are required names and remain unchanged. Base path `/api`; JSON UTF-8. Protected routes use `Authorization: Bearer <token>`. Exact optional response fields are proposals. Consistent errors: `{timestamp,status,code,message,path,correlationId}`.

## REST

| Method/path | Auth | Contract |
|---|---|---|
| `GET /api/health` | public | `200 {"status":"ok"}`; liveness only. |
| `POST /api/auth/signup` | public | Body `{email,password,name}`. `201 {token,user:{id,email,name,role}}`; duplicate email `409`, invalid input `400`. Role is assigned server-side as FAN. |
| `POST /api/auth/login` | public | Body `{email,password}`. `200 {token,user:{id,email,name,role}}`; invalid credentials `401`. |
| `GET /api/matches` | fan/admin | `200 [{id,status,teams,score,innings,updatedAt}]`; empty array valid. |
| `GET /api/matches/{id}/balls?since={seq}` | fan/admin | `200 {balls:[BallEvent...]}` strictly increasing `seq > since`; default since 0, nonnegative integer. `404` unknown match. |
| `POST /api/matches/{id}/predictions` | fan | Body `{innings,over,bucket}` where bucket is exactly `0-5`, `6-10`, or `11+`. `201 {id,innings,over,bucket,createdAt}`. `409` duplicate or locked over. |
| `GET /api/matches/{id}/leaderboard` | fan/admin | `200 {entries:[{rank,userId,name,points}]}` deterministic order. |
| `POST /api/matches/{id}/chat` | fan | Body `{text}`. `201 {id,userId,name,text,createdAt}` accepted; `422` abusive/uncertain moderation rejection; `429` over five messages in rolling 10 seconds. |
| `POST /api/matches/{id}/ask` | fan | Body `{question}`. `200 {answer}`; unsupported facts receive a clear refusal, not invented figures. `503` if no usable answer service. |
| `POST /api/matches/{id}/simulate` | admin | Request body may be omitted for normal tick or `{action:"advance"}` for admin-triggered tick; `202 {status:"accepted"}`. `403` non-admin. Define exact administrative action before implementation. |

Ball event baseline: `{type:"ball",seq,matchId,innings,over,ball,runs,wicket,extras,legal,score:{runs,wickets,overs,runRate},commentary?}`. `seq` is an increasing integer per match; score is post-delivery. Extras fields should distinguish wide/no-ball/bye/leg-bye. Commentary may be absent/pending; never delay delivery for it.

## WebSocket

Connect `wss://host/ws?matchId={id}&since={lastAppliedSeq}`. Authenticate bearer token using a supported secure handshake mechanism (prefer same-site secure cookie or a short-lived single-use WS ticket; do not put long-lived JWT in URL). Origin allowlist required. Server sends each delivery as the same `BallEvent` JSON with `type:"ball"` and strictly increasing `seq`.

On reconnect, client supplies last fully applied sequence. Server replays all committed events with greater sequence, then transitions to live without gaps. Client ignores `seq <= lastAppliedSeq`, applies only next sequence; on a detected gap it pauses application and fetches REST history, or reconnects from last contiguous cursor. If replay buffer cannot be maintained, close with retryable policy code and let client retry. Heartbeat/ping, idle timeout, authorization failure and close codes are implementation details to define in KL-002. No chat WS contract is required by current scope.

## Security and validation

Use TLS in public deployment. Enforce ownership/role policy server-side. Bound body and text lengths; reject invalid bucket, negative sequence, malformed IDs and unknown fields according to chosen Jackson policy. Never return password hash or secrets. Add explicit pagination before history size becomes unbounded; initial demo may support all rows after cursor with a documented maximum page and continuation behavior.
