# AI Development Usage Log

## Scope and evidence

This summary was prepared from 19 Krikbuzz-related Codex session files under the developer’s local session archive and the repository’s Git history. The session files were streamed line by line; only dates and KL task-heading text were used to build this summary. Raw transcripts, private machine paths, session IDs, credentials, provider payloads, and tool output are not included.

Git commits are evidence that code or documentation was committed, not proof that every proposed behavior was implemented or tested. Test results below are reported separately from live deployment observations.

## Timeline

| Date | Development activity | Evidence classification |
|---|---|---|
| 2026-12-22 | Requirements and architecture planning; Spring Boot project foundation; initial PostgreSQL model and persistence; health/security work. | Session task headings and initial architecture/foundation commits. Planning requests are not treated as implementation proof. |
| 2026-12-23 | JWT authentication and roles; cricket scoring and simulator; transactional delivery/outbox; WebSocket replay; predictions and leaderboard; fan chat; initial Spring AI integration; React match centre. | Git feature commits and follow-up fix requests. Local behavior is supported by later tests, not by the commit titles alone. |
| 2026-12-24 | Frontend component and browser E2E work; accessibility checks; simulator rollover and reliability tests; credential cleanup; Gitleaks CI repair; isolated Git history sanitization. | Session headings, test/CI work, and sanitized-history commits. Prior browser results are reported in the README; manual accessibility work remains incomplete. |
| 2026-12-26 | Extended availability requirements and deployment reliability planning. | Session task heading and deployment documentation. Planning does not prove a continuously available service. |
| 2026-12-27 | PostgreSQL 19 compatibility and Render/Cloudflare deployment work; restart/cold-start and three-second simulator contract fixes; Groq adapter and provider-response fixes; Ask grounding and moderation regressions. | Git commits, local test runs, and operator-supplied production symptoms. Public deployment behavior remains unverified in this audit. |

## What AI assistance contributed

Codex assistance is evidenced for requirements analysis, architecture and contract drafts, implementation proposals, code changes, debugging, test design, security reviews, and documentation. The session history shows iterative requests after test failures and production symptoms rather than a single generated application. The developer supplied project decisions and constraints, provided sanitized production observations and model availability information, and ran Windows validation commands. This is collaborative AI-assisted development; it should not be represented as code written entirely without AI assistance. The developer remains responsible for understanding and explaining the implementation and deciding what to submit.

No other development-time AI tool is identified in the reviewed session headings. This statement is limited to the evidence reviewed and is not an assertion about tools outside the available session archive. Groq is described separately below because it is an application runtime provider, not the development assistant.

## Runtime AI in the application

- `AI_PROVIDER=none` uses deterministic match answers and commentary fallback with no provider call.
- Groq is an optional runtime provider behind the application `AiProvider` interface. Its adapter calls Groq’s OpenAI-compatible HTTP endpoint. The configured models are `openai/gpt-oss-20b` and `openai/gpt-oss-safeguard-20b`; keys belong in the deployment secret store only.
- Spring AI 2.1.1 provides the optional Google GenAI integration. No live Google model request is part of the evidence below.
- Ask answers simple facts directly from a PostgreSQL-derived snapshot. Other model responses are limited to supplied context and pass response validation. Unsupported facts must be declined or fall back; deterministic output is not described as LLM output.
- Per-delivery commentary is scheduled after the delivery transaction commits and runs on a bounded asynchronous queue. A slow or unavailable model does not hold scoring or WebSocket fan-out. The app’s small commentary budget and provider quotas mean that not every ball can receive LLM-generated commentary; fallback is expected.
- Semantic chat moderation is opt-in. Deterministic checks run first. A valid provider rejection maps to HTTP 422; invalid or unavailable AI moderation fails closed with HTTP 503 before chat persistence/broadcast. The operator reported live Groq safeguard HTTP 400 and consequent 503 behavior. This audit has not verified the current deployed response or quota.

## Validation and production claims

- During the KL-020 audit, `mvnw.cmd "-DargLine=-Duser.timezone=UTC" clean verify` passed: 138 tests, zero failures/errors/skips, using disposable PostgreSQL 17 Testcontainers.
- During the KL-020 audit, frontend typecheck, ESLint, production build, 10 component tests, and 9 protocol tests passed. Playwright and axe results (2 browser tests; zero reported violations) are user-reported from the earlier Windows run and were not rerun here.
- A prior local 50-client WebSocket benchmark is reported as 250 fan-out frames with no gaps/duplicates and record-creation-to-receipt p50/p95 near 100/248 ms. This is one local benchmark, not commit-to-receipt latency or public production capacity.
- The KL-020 full-history Gitleaks scan found zero leaks across 28 commits.
- Operators supplied live deployment URLs and previously reported working flows, and also reported the Groq 400/503 symptom. During this documentation audit, the runtime frontend, backend health endpoint, and GitHub metadata API could not be reached. Live health, repository visibility, database connectivity, and current deployed behavior are therefore not marked verified here.

## Source trail

The implementation and current behavior are documented in [ARCHITECTURE.md](../ARCHITECTURE.md), [API_CONTRACT.md](API_CONTRACT.md), [AI_EVALUATION.md](AI_EVALUATION.md), and [DEPLOYMENT_RUNBOOK.md](DEPLOYMENT_RUNBOOK.md). Git commit history remains the source for code chronology; this usage log summarizes development assistance and does not replace that history.
