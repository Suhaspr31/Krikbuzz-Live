# AI Evaluation Plan and Evidence

## Current behavior

The app has distinguishable paths. `DETERMINISTIC` answers derive from a PostgreSQL match snapshot; `FALLBACK` says the stored facts do not support an answer or that provider execution failed. `AI` is returned only when the optional Spring AI Google GenAI adapter is configured and a guarded provider response is accepted. Commentary rows persist `AI` or `FALLBACK` provenance. Chat moderation is deterministic by default; when `AI_CHAT_MODERATION_ENABLED=true` and a provider is configured, deterministic checks run first and the provider makes an additional semantic allow/reject decision. No live model key or live provider request was used for the current test evidence.

Default `AI_PROVIDER=none` costs ₹0 in provider usage. The checkout now supports Spring AI 2.1.1 Google GenAI and Groq's OpenAI-compatible API. Groq was absent from the prior checkout; an authenticated model-list request from the operator's Groq Free organization returned `openai/gpt-oss-20b`, `openai/gpt-oss-120b`, and `openai/gpt-oss-safeguard-20b` among its available IDs. The configured default Groq models are `openai/gpt-oss-20b` for generation and `openai/gpt-oss-safeguard-20b` for chat moderation. The API's model-list response verifies current visibility, not a sustained quota guarantee. Groq states exact RPM/RPD/TPM/TPD limits are organization-level and visible in its Limits page; this report does not invent those values. Application caps are independent: 10 commentary calls/hour, 5 Ask calls/hour and 20 moderation calls/hour, with a separate 20 calls/hour ceiling for each actual model. A 429 cooldown is scoped to the model that returned it.

Google remains available with `AI_PROVIDER=google-genai`, server-side `GEMINI_API_KEY` and optional `GEMINI_MODEL`; its default is `gemini-3.5-flash-lite`. Google publishes free-tier pricing for that model but account access and rate limits vary; free-tier content may be used to improve products. The no-paid-usage route is Groq Free with no billing/payment enabled, or `AI_PROVIDER=none`. Verify the account plan before enabling either provider. No key is included in this repository.

Groq configuration is: `AI_PROVIDER=groq`, `GROQ_API_KEY` as a server secret, `GROQ_MODEL=openai/gpt-oss-20b`, `GROQ_MODERATION_MODEL=openai/gpt-oss-safeguard-20b`, and optional `GROQ_BASE_URL=https://api.groq.com/openai/v1`. Google remains `AI_PROVIDER=google-genai`; `AI_PROVIDER=none` remains no-key. Groq uses its OpenAI-compatible chat-completions endpoint through the `AiProvider` port. Moderation sends JSON Object Mode, which Groq documents for the safeguard model; it uses the documented `violation`, `category`, and `rationale` decision form. Safe examples use `category: null`, while violations use a category string. The parser accepts those forms and fails closed for malformed output. Commentary uses GPT-OSS low reasoning effort, suppresses returned reasoning, and has a 384-token completion budget so short final text has room beyond reasoning tokens. Truncated responses remain rejected and use deterministic fallback. HTTP failures log only sanitized provider error type, code, and parameter identifiers, never response bodies, prompts, or chat text. Groq model calls are mocked in tests; no live model request is made. On Groq HTTP 429, the adapter captures `Retry-After`; calls pause for that exact model, capped at one hour, with no immediate retry. If the header is missing, the bounded repeated-failure cooldown applies to that model. Provider timeouts remain bounded by `AI_TIMEOUT_MS`.

`AI_CHAT_MODERATION_ENABLED=false` is the safe default. Set it to `true` only with `AI_PROVIDER=groq` or another explicitly configured provider and a server-side key in the deployment secret store. With the toggle on, the safeguard model must return the documented JSON policy decision; a violation returns HTTP 422. Missing provider, malformed output, timeout, quota/429, or outage fails closed with HTTP 503 and no chat persistence or broadcast. Chat content is sent to the configured provider when this option is enabled. Provider-active and deterministic modes are logged without user text. Separate per-feature caps reserve request capacity for Ask and moderation, and separate per-model rolling counters and cooldowns prevent a Groq 429 for one model from throttling the other. Budget exhaustion means new AI moderation requests receive 503 rather than silently being called AI-moderated. After Groq 429, the `Retry-After` seconds are returned to chat callers, and further calls to that model are held during the bounded cooldown.

At a three-second delivery cadence, there are 20 balls/minute, 1,200/hour and 28,800/day. The application commentary cap is 10 calls/hour, before provider quotas or failures; overflow and budget exhaustion use stored deterministic commentary. Therefore, this configuration cannot provide genuine LLM commentary on every ball. No per-ball LLM compliance or live provider performance is claimed. There is no response cache currently. Commentary and Ask calls are bounded, use provider timeouts, and reject unsupported numeric claims.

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

The corpus is not a statistically representative LLM benchmark. It does not measure real Gemini moderation accuracy, hallucination rate, latency, token usage or cost. Provider-mocked chat integration tests verify allow, 422 reject and fail-closed 503 behavior without sending chat content externally. A live-provider evaluation requires an explicitly configured key and a separate approved run.

## Limits

Ask context includes the current striker and non-striker names from the persisted innings slots and cycle roster, along with the score, innings, overs, and sequence. Role questions are answered deterministically from those values; if the stored roster is absent, Ask returns an explicit unavailable answer rather than asking a model to guess. The app must still decline unsupported player/venue/prediction questions. LLM moderation is optional, not active in default configuration, and is not proof that all abusive content will be detected. A provider outage fails closed for chat while ball persistence and WebSocket fan-out remain independent of provider completion.
