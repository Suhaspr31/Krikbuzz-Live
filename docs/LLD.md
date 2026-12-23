# Low-Level Design

Java package root `com.krikbuzz.live`. KL-008 adds authenticated fan chat, durable history, deterministic baseline moderation, rate limiting and a separate realtime stream. AI commentary and grounded question workflows remain future work.

| Module | Important classes / responsibility |
|---|---|
| identity | `AuthController`, `AuthService`, `UserRepository`, `PasswordEncoder` integration, `JwtService`, `JwtAuthenticationFilter`, role policies. Signup uniqueness and password hashing. |
| match | `MatchController`, `MatchQueryService`, `ScoringService`, `DeliveryRepository`, `MatchSequenceRepository`, `ScoreCalculator`, `Delivery`, `MatchState`. Scoring transaction owns sequence, delivery, score and outbox. |
| realtime | `MatchWebSocketHandler`, `MatchWebSocketHandshakeInterceptor`, `WebSocketReplayService`, `RealtimeSessionRegistry`, bounded `RealtimeClient`, `OutboxDispatcher`, `OutboxDispatchService`. Register-buffer-replay-drain state machine; event is `{type:"ball",matchId,seq,...}`. |
| simulator | `DemoSimulator`, `SimulatorLeaseService`, `SimulationScript`, scheduled tick. Single lease, fenced generation and idempotent scoring command. |
| predictions | `PredictionController`, `PredictionService`, `PredictionRepository`, `PredictionSettlementService`, `LeaderboardQueryService`. Unique user/innings/over; lock before first delivery; settlement transaction with unique award. |
| chat | `ChatController`, `ChatService`, `ChatRateLimiter`, `ChatModerationService`, `ChatHistoryStore`, `ChatBroadcastDispatcher`, `ChatCommitListener`, `ChatWebSocketHandler`, match-scoped `ChatSessionRegistry` and bounded `ChatRealtimeClient`. |
| ai | `CommentaryService`, `QuestionService`, `VerifiedMatchFactsRepository`, `AiProvider` interface, provider adapters, bounded `AiTaskExecutor`. Commentary status can be pending/ready/failed; question prompt receives facts only. |
| common | DTO validation, `ApiExceptionHandler`, error DTO, clock, correlation/logging configuration. |

Implemented entities include `AppUser`, `Team`, `Player`, `CricketMatch`, `MatchCycle`, `InningsState`, `MatchCyclePlayer`, `DeliveryRecord`, `MatchEventOutbox`, `Prediction`, `PredictionAward`, `ChatMessage`, and `AiCommentary`. Repositories are in `com.krikbuzz.live.persistence`. `PredictionBucketConverter` maps Java bucket enums to the contract literals `0-5`, `6-10`, and `11+`.

KL-004 implements `AuthController`, `AuthService`, validated request/response records, `JwtTokenService`, `JwtConfiguration`, and `DatabaseRoleJwtConverter`. Resource Server/Nimbus validates HS256 signature, expiry, issuer, and audience. The JWT subject is a UUID; current authority is fetched from `AppUserRepository` on each protected request. Signup fixes role to FAN and catches both pre-check duplicates and unique-constraint races.

`CricketMatchRepository.findByIdForUpdate` is the row-lock boundary. `MatchSequenceAllocator` offers a transactional allocation primitive. `DeliveryPersistenceService.persist` locks the match, allocates sequence, updates innings aggregates, and persists delivery plus JSONB outbox row in one transaction. `OutboxDispatchService` claims ordered bounded batches using `FOR UPDATE SKIP LOCKED`, enqueues to local bounded queues, and marks rows relayed in its transaction. Delivery rows—not the relay marker—are replay authority.

KL-007 uses the existing `Prediction` and `PredictionAward` entities. `PredictionService.submit` locks the same match row as scoring, resolves the latest cycle/current innings, rejects an optional stale cycle, and checks the target over in committed delivery rows before insert. The request is immutable and the unique user/cycle/innings/over constraint is the final duplicate guard. The JWT subject supplies the user ID.

`MatchScoringService` invokes `PredictionSettlementService` before its transaction commits. Six legal deliveries settle a normal over; wides/no-balls contribute their persisted `total_runs` but do not advance the legal-delivery count. A terminal innings settles a started partial final over and marks open predictions for later unstarted overs `VOID`. `prediction_award` has one unique row per prediction; award insert plus prediction state update share the scoring transaction. `PredictionSettlementReconciler` scans open predictions on startup and derives recoverable results from delivery rows. Leaderboards sum only this ledger.

Leaderboard reads page at most 100 rows. Order is total points descending, earliest positive-point settlement ascending with nulls last, then user UUID ascending. Accuracy is exact bucket matches over settled predictions; an adjacent 3-point result is not an exact match. Leaderboard endpoints require FAN or ADMIN; prediction self-reads are restricted to the JWT subject. KL-006 public ball events remain unchanged; prediction/leaderboard notifications are deferred rather than sharing delivery sequence numbers.

The `/ws` handshake validates match ID, nonnegative exclusive cursor, existence, and explicit browser-origin allowlist. It rejects URL credentials and accepts no client messages. Each socket has 128-event replay/outgoing bounds, with a shared eight-thread sender pool, four-thread replay pool, and 100-session cap. Slow or gapped clients close with 1013 and reconnect from their last processed sequence. Send/replay failures use 1011/1012. Executors stop during context shutdown.

Replay registers the connection before reading the committed high-water sequence. It reads persisted deliveries for `since < seq <= boundary` in 128-row pages, checks contiguity, then drains buffered events above the boundary. Overlap at or below the boundary is deduplicated. Outbox dispatch and the session registry are process-local; complete fan-out is supported for one application instance. Multi-instance deployment requires a shared broker.

Chat uses a separate match-local `chat_seq`, never the ball `seq`. The V4 cursor row serializes allocation and durable publication progress. The REST history API reads `APPROVED` rows and pages newest-first with an exclusive `before=chatSeq` cursor. `/ws/chat` registers a buffering client, reads a database boundary, replays up to 128 records, then merges live events above that boundary. The after-commit listener locks `chat_match_cursor`, reads any committed sequence gap in order, queues events through the local session registry and advances `last_published_seq`. A rollback creates neither a durable row nor a listener callback.

Chat submission derives user identity from the JWT subject. The service NFC-normalizes text, collapses whitespace, rejects control/malformed Unicode and enforces 500 code points. Deterministic rules reject configured blocked terms, three or more links and an identical user/match message within 30 seconds. Accepted rows are tagged `APPROVED`; rejected bodies are not stored. The rolling limiter permits five attempts per user per ten seconds, holds at most 10,000 in-process user windows and expires idle windows. These controls are single-instance only. This is a local baseline, not semantic or AI moderation; it cannot reliably detect nuanced harassment, hate, threats or context, so the SRS M5 AI wording remains open.

## Transaction and concurrency rules

Scoring: lock match row (`SELECT ... FOR UPDATE`), validate match/innings, calculate legal-ball and score delta, allocate next sequence, insert ball, update aggregate state, insert outbox row, commit. A failed transaction consumes neither sequence nor score. Publish only committed outbox rows; mark delivered after send, tolerate duplicate relay. Sequence is never reset at innings or simulator cycle.

Prediction submit and first-ball transition serialize on the match/innings/over state row. Accept only if the over has not started; unique `(user_id, match_id, innings_no, over_no)` prevents duplicate submissions. On over completion, settle each prediction and insert one unique award in a transaction. Define bucket from aggregate over runs under the agreed extras policy. Points are calculated once, and leaderboard sums persisted awards.

## Error and configuration conventions

Use a stable response shape `{timestamp, status, code, message, path, correlationId}`. 400 validation, 401 missing/invalid token, 403 role denial, 404 missing resource, 409 duplicate/locked conflict, 422 moderation rejection, 429 rate limit, 503 unavailable dependency. Never expose stack traces or secrets. Externalize DB URL, JWT key, AI provider key/model, CORS origins, timeouts and simulator setting. Migrations are the schema authority; avoid runtime schema mutation.
