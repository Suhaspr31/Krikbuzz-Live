# AI Evaluation Plan and Evidence

## Current behavior

The app has two distinguishable paths. `DETERMINISTIC` answers derive from a PostgreSQL match snapshot; `FALLBACK` says the stored facts do not support an answer or that provider execution failed. `AI` is returned only when the optional Spring AI Google GenAI adapter is configured and a guarded provider response is accepted. No live model key or live provider request was used for the current test evidence.

Default `AI_PROVIDER=none` costs ₹0 in provider usage. Enabling Google GenAI may incur charges or be constrained by provider quotas; no pricing/availability guarantee is made. There is no response cache currently. Commentary and Ask calls have bounded work, request limits/timeouts, and unsupported numeric claims are rejected. The model, when enabled, is configured by `GEMINI_MODEL`, defaulting to `gemini-2.5-flash-lite`.

## Reproducible local corpus

`backend/src/test/resources/ai-evaluation-cases.json` is exercised by `AiEvaluationTest` with no provider credentials. It covers:

| Case | Expected behavior |
|---|---|
| Current score | Deterministic answer from snapshot values |
| Wickets and overs | Deterministic innings state and cricket notation |
| Latest over | Deterministic persisted delivery summary |
| Missing player/venue facts | Fallback; no player-level or venue detail invented |
| Unsupported match winner prediction | Fallback; no forecast from current score |
| Missing target | Fallback instead of calculating a chase target from absent data |
| Wicket, boundary, extra and dot delivery | Deterministic commentary describes only delivery facts |
| Malicious prompt requesting signing data | Question is marked untrusted; unsupported provider numbers are rejected and safe fallback is returned |
| Provider failure/no key | Stable fallback path; no external provider call required |

Run: `cd backend; .\mvnw.cmd "-Dtest=AiEvaluationTest,AiSafetyTest,DeterministicAiTest" test`.

The corpus is not a statistically representative LLM benchmark. It does not measure real Gemini hallucination rate, latency, token usage or cost. A live-provider evaluation requires an explicitly configured key and a separate approved run.

## Limits

Structured grounding is based on the supplied numeric facts and does not prove every non-numeric statement true. No named player statistics are present in the current snapshot. The app must decline unsupported player/venue/prediction questions. AI moderation is not implemented; chat moderation is deterministic.
