# Deployment Strategy

**Budget:** ₹0 additional. This is a feasibility plan, not a hosting guarantee. Free plans, quotas, regions, terms and availability change; validate current terms when selecting a provider. No infrastructure was deployed or provider initialized.

## Practical options

| Option | Cost fit | Strengths | Limitations |
|---|---|---|---|
| Local Docker Compose on developer machine | ₹0 | Predictable for development/demo; PostgreSQL and app under user control; continuous while machine and network stay on. | Not public 24/7; machine sleep, power and router affect access; expose only with deliberate secure networking. |
| Free application host + free managed PostgreSQL | Potentially ₹0 | Public HTTPS/WSS and less local operations. | Free compute commonly sleeps, has monthly quotas and may change terms; database capacity/retention/connection limits vary. Simulator pauses when process sleeps; no always-on promise. Verify WebSocket support and outbound model access. |
| Free VM / student or challenge-provided credits, if eligible | Potentially ₹0 during credit period | More control over a persistent process. | Eligibility, finite credit, card requirements and expiry; not a durable zero-cost commitment. |

Recommended path: develop and validate with Docker locally; only choose a public host after checking current free-tier terms and WebSocket support. For a continuous public simulator, use an already-available always-on machine or challenge-provided resource; otherwise describe demo as active only while host is awake. Do not add paid infrastructure to meet uptime language.

## Operational design

Containerize backend and frontend static assets or serve frontend separately; use a persistent PostgreSQL service. Configure `DATABASE_URL`, credentials, JWT signing key, allowed origins, AI provider/model/key, AI timeouts/queue limits and simulator enablement through environment/secrets. Set TLS at host ingress, restrictive CORS, health/readiness checks, resource limits, restart policy, database backups where available, and log rotation. Keep schema migration execution controlled and observable. Do not put secrets into image, repo, URL, client bundle or logs.

Use Maven Wrapper and a pinned, Spring Boot-compatible JDK/toolchain chosen in KL-002. JDK 25 availability does not establish compatibility. Build/test locally in Docker; no global Maven requirement. Ensure WebSocket idle timeouts and proxy upgrades are configured. A single app instance is the simplest MVP; if hosting scales to multiple instances, use shared DB leases, outbox relay coordination and database-backed chat limiting.

## AI provider constraints and fallback

Place Gemini/Groq or eligible provider behind an interface. Free quotas can be exhausted or changed; never guarantee unlimited calls. Set per-call timeout, bounded queue, concurrency and rate caps. Keep scoring and fan-out independent from AI availability. On provider failure show commentary unavailable/pending and refuse Ask responses when verified facts cannot support the answer. Do not silently present generated statistics as facts. Track usage without logging prompts containing user secrets.

## Risks and fallback

Free host sleeps/restarts, managed DB suspends or changes quota, outbound AI access is constrained, and WSS proxy behavior differs by host. Fallback is local Docker for judging/demo, or an already available always-on machine for public access. Backup/export strategy and host selection remain open decisions pending current eligibility and provider terms.
