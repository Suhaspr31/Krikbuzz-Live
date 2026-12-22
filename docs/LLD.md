# Low-Level Design

Proposed Java package root `...krikbuzz`; names below are design roles, not existing classes. No application code exists yet.

| Module | Important classes / responsibility |
|---|---|
| identity | `AuthController`, `AuthService`, `UserRepository`, `PasswordEncoder` integration, `JwtService`, `JwtAuthenticationFilter`, role policies. Signup uniqueness and password hashing. |
| match | `MatchController`, `MatchQueryService`, `ScoringService`, `DeliveryRepository`, `MatchSequenceRepository`, `ScoreCalculator`, `Delivery`, `MatchState`. Scoring transaction owns sequence, delivery, score and outbox. |
| realtime | `MatchWebSocketHandler` (or Spring messaging handler), `ReplayService`, `SessionSubscription`, `MatchEventRelay`, `OutboxPublisher`. Subscribe-buffer-replay-drain state machine; client event is `{type:"ball",seq,...}`. |
| simulator | `DemoSimulator`, `SimulatorLeaseService`, `SimulationScript`, scheduled tick. Single lease, fenced generation and idempotent scoring command. |
| predictions | `PredictionController`, `PredictionService`, `PredictionRepository`, `PredictionSettlementService`, `LeaderboardQueryService`. Unique user/innings/over; lock before first delivery; settlement transaction with unique award. |
| chat | `ChatController`, `ChatService`, `ChatRateLimiter`, `ModerationPort`, provider adapter. Limit check and persistence; fail closed for uncertain moderation per defined policy; abusive content returns 422. |
| ai | `CommentaryService`, `QuestionService`, `VerifiedMatchFactsRepository`, `AiProvider` interface, provider adapters, bounded `AiTaskExecutor`. Commentary status can be pending/ready/failed; question prompt receives facts only. |
| common | DTO validation, `ApiExceptionHandler`, error DTO, clock, correlation/logging configuration. |

## Transaction and concurrency rules

Scoring: lock match row (`SELECT ... FOR UPDATE`), validate match/innings, calculate legal-ball and score delta, allocate next sequence, insert ball, update aggregate state, insert outbox row, commit. A failed transaction consumes neither sequence nor score. Publish only committed outbox rows; mark delivered after send, tolerate duplicate relay. Sequence is never reset at innings or simulator cycle.

Prediction submit and first-ball transition serialize on the match/innings/over state row. Accept only if the over has not started; unique `(user_id, match_id, innings_no, over_no)` prevents duplicate submissions. On over completion, settle each prediction and insert one unique award in a transaction. Define bucket from aggregate over runs under the agreed extras policy. Points are calculated once, and leaderboard sums persisted awards.

## Error and configuration conventions

Use a stable response shape `{timestamp, status, code, message, path, correlationId}`. 400 validation, 401 missing/invalid token, 403 role denial, 404 missing resource, 409 duplicate/locked conflict, 422 moderation rejection, 429 rate limit, 503 unavailable dependency. Never expose stack traces or secrets. Externalize DB URL, JWT key, AI provider key/model, CORS origins, timeouts and simulator setting. Migrations are the schema authority; avoid runtime schema mutation.
