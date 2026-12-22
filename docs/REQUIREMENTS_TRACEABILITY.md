# Requirements Traceability

This maps requirements to planned components and verification. Nothing listed is implemented yet.

| Requirement | Planned components | Verification |
|---|---|---|
| M1 auth and roles | identity module, JWT filter/service, security policies | unit password/token tests; integration signup/login; contract 401/403; admin endpoint role tests |
| M2 durable sequence/scoring | ScoringService, ScoreCalculator, match/delivery/outbox repositories | scoring unit matrix; PostgreSQL transaction integration; concurrent sequence allocation; rollback leaves no gap; extras/legal-ball cases |
| M3 realtime/reconnect | ReplayService, WebSocket handler, outbox relay | replay/live race integration; client dedupe/gap tests; 50-client load with latency and loss metrics; relay crash recovery |
| M4 predictions | PredictionService, settlement, award and leaderboard queries | boundary bucket tests; lock-vs-first-delivery race; duplicate submit; exactly-once settlement; leaderboard integration |
| M5 chat | ChatService, limiter, ModerationPort | rolling-window concurrency test; provider moderation contract; fail-safe policy test; abusive 422 API contract |
| M6 commentary and questions | async executor, provider adapter, verified facts query | bounded queue/timeout tests; failure does not block scoring; grounding tests with numeric fact allowlist and unsupported-question refusal |
| M7 frontend quality | React pages/components and accessibility patterns | responsive viewport checks; keyboard/screen-reader review; loading/empty/error component tests; browser journey tests |
| M8 demo simulator | lease service, scheduled tick, cycle state | fake-clock schedule tests; multi-worker lease test; restart/cycle reset integration; sequence remains monotonic |

Cross-cutting: migration from empty database; configuration/secret checks; API schema compatibility; structured errors; logs without credentials; dependency vulnerability review; deployment smoke test. Requirement owner should define exact p95 machine/profile and supported innings rules before release acceptance.
