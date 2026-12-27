# Public deployment and availability runbook

## Target and current status

Required availability extends through **2027-02-01 23:59 IST**, equal to **2027-02-01 18:29 UTC**. The laptop must be off the runtime path. This repository has a production Compose foundation under `infra/production/`, but no VM, public DNS, HTTPS/WSS endpoint, external monitor, backup destination, restore evidence, or live deployment has been verified. This is not an uptime guarantee.

## Hosting assessment

Oracle Cloud Always Free is the preferred first option to assess. Oracle documents A1 Always Free usage equivalent to 2 OCPUs and 12 GB RAM, subject to home-region capacity and account eligibility. Oracle also documents reclamation of idle Always Free compute when CPU, network, and A1 memory metrics stay below thresholds during a seven-day period. Do not rely on the app simulator to evade that policy or generate artificial traffic. Always Free outages, capacity limitations, account review, and provider policy can interrupt the service. Verify actual tenancy quota/eligibility and resource cost before choosing a shape. [Oracle Always Free resources](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm)

The VM requires Docker Compose and should fit PostgreSQL, Java 25, Caddy, and Nginx inside available memory. Persistent app state is in the PostgreSQL named volume. Compose uses `restart: unless-stopped`; systemd starts the Compose project when Docker starts after a reboot. PostgreSQL is not host-published. Caddy owns ports 80/443, renews TLS, and reverse proxies frontend/API/WebSocket traffic. Nginx upgrades `/ws` connections. Both frontend and backend are same-origin over HTTPS/WSS.

## Runtime behavior

`infra/production/compose.yml` sets `DEMO_SIMULATOR_ENABLED=true` and `OUTBOX_DISPATCHER_ENABLED=true`. The simulator bootstraps the demo identities idempotently and continues creating deliveries without browser clients. Outbox delivery resumes from the database after a restart. The match WebSocket accepts a sequence cursor and replays persisted delivery events from PostgreSQL after a reconnect. PostgreSQL, backend `/api/health`, and frontend have Docker health checks. The app waits for PostgreSQL readiness before starting; systemd and Docker restart policies cover VM and container restarts.

Active-over simulation uses a 3-second delivery interval. At each upcoming-over boundary, the simulator pauses for the configured prediction window (`PREDICTION_WINDOW_SECONDS`, accepted range 12–20 seconds). Set this to `12` in Render to match the current production configuration; the application default remains 18 seconds. The public read-only `/api/matches/{matchId}/prediction-window` response drives the UI countdown; prediction writes still validate the deadline while holding the match row lock. This adds the configured window duration per over and is intentionally visible to fans.

The prediction deadline is currently wall-clock based. If Render sleeps or the backend/database is unavailable for longer than the remaining window, the window expires while the service is down; the simulator does not invent deliveries for that time and resumes from committed state after recovery. Extending a partially elapsed window across downtime would require durable pause accounting and a schema migration. Do not claim that users receive a full prediction window after every cold start until that change is designed, migrated and tested against a disposable database.

## Durable state, growth and retention

The delivery ledger is the source of truth. `cricket_match.last_seq`, cycle and innings totals, each delivery, prediction awards, and each outbox event are committed in the scoring transaction. Unique match/sequence and delivery/outbox constraints prevent duplicate committed deliveries and duplicate outbox rows. A restart resumes at `last_seq + 1`; it does not synthesize balls for sleep time. The lease is database-backed and expires after eight seconds, so a new process can take ownership while stale owners cannot proceed after takeover. Startup bootstrap uses conflict-safe inserts and is idempotent. Ask the Match reads persisted deliveries, so history remains queryable after restart.

At the currently reported 14 MB database size, no growth rate has been measured. With a 3-second interval and a 12-second boundary pause, the simulator can still create many thousands of ledger/outbox/commentary rows per day. `delivery_record` cannot be removed safely under the current foreign keys and is needed for replay, score reconstruction, prediction settlement and historical questions. Keep it and settled prediction data. `ai_commentary` is one row per delivery and also has a restrictive delivery foreign key; retain it unless a reviewed archival design preserves historical queries. Published `match_event_outbox` rows are redundant with the delivery ledger for replay and could be pruned after an approved backup/retention policy, but do not purge anything in the live database without an explicit maintenance plan and restore test. Pending outbox rows must never be removed. No automatic cleanup is configured.

Before the February 2027 availability endpoint, record daily table counts and database size, review provider limits, and alert well before quota. The safe next step is an off-database, encrypted archive plus a disposable restore/replay test; do not delete source rows as part of that first archival exercise. If archival becomes necessary, design a separate archive/read path and additive migration, then test cursor replay, Ask the Match and leaderboard history before any retention change.

Host and JVM timezone are UTC, as are Hibernate/JDBC. Final deadline in UTC is **2027-02-01 18:29 UTC**. Verify NTP/time synchronization on the VM and check the UTC clock before deployment.

## Deployment steps (after VM/domain authorization)

1. In OCI, confirm the A1 instance and boot storage are Always Free for the account and home region, capacity is available, all resource quotas fit, and estimated cost is ₹0. Create/attach durable boot/block storage. Open inbound 80/443 and tightly restrict SSH; do not expose PostgreSQL 5432.
2. Point a domain A/AAAA record to the VM. Install Docker Engine/Compose and OCI CLI. Install the repository at `/opt/krikbuzz`.
3. Copy `infra/production/env.example` to `/opt/krikbuzz/.env`. Set owner to root and mode `0600`. Fill in the domain, new random PostgreSQL password, and new 32-byte random Base64 JWT key. Never reuse previous development values or put credentials in Git, command-line arguments, images, browser bundles, or logs. `AI_PROVIDER=none` remains the zero-provider-cost mode.
4. Run `docker compose --env-file /opt/krikbuzz/.env -f infra/production/compose.yml config -q` to check interpolation without outputting expanded configuration. Build and start with the systemd unit `infra/production/krikbuzz-compose.service`, installed at `/etc/systemd/system/krikbuzz-compose.service`: run `systemctl enable --now krikbuzz-compose.service`.
5. Verify all container health states. From a separate network verify `https://<domain>/`, `https://<domain>/api/health`, public match summary, WebSocket handshake and sequence increase. Disconnect/reconnect a client using its last sequence and prove replay has no gap or duplicate. Verify Caddy TLS issuance and renewal logs without printing environment values.

Do not set a paid VM, managed database, load balancer, trial resource, or paid monitor unless the owner explicitly approves the cost. No provisioning has occurred.

## External monitoring

Create an external HTTPS monitor for `/api/health` and a frontend keyword monitor for the expected page title. Configure email/mobile alerts and test an actual alert. Consider a TCP/443 monitor as a separate edge signal. A free plan has finite features and latency; UptimeRobot currently documents 5-minute checks on its Free plan, so alerts can take several minutes and plan terms can change. Re-check terms and use any provider at its ordinary monitoring rate; do not send artificial application traffic. [UptimeRobot Free plan](https://help.uptimerobot.com/en/articles/11604710-who-should-use-uptimerobot-s-free-plan)

Monitoring must be outside the VM. It should not require credentials or write operations. `/api/health` currently reports process health and does not prove public WSS delivery; verify WSS and simulator progression separately during deployment and after restart.

## Backup and restore gate

Daily PostgreSQL backups must be sent off-VM to a private durable object-storage bucket, retained for at least 14 days, and restore-tested in a disposable database. Verify backup integrity and alert on a missed upload. A same-VM backup is not sufficient for VM loss. The repository does not yet include an automated uploader because no user-owned bucket, identity/policy, or destination authorization was supplied. Do not point an unreviewed job at a database or cloud destination. This remains a deployment blocker.

Restore procedure after an authorized backup destination and disposable restore test exist:

1. Verify the selected archive and target database identity before restore; stop backend writes.
2. Restore the custom-format `pg_dump` archive into an isolated PostgreSQL 17 instance first, verify Flyway state, match sequence and replay, then approve a production restore window.
3. Take a fresh backup before production restore. Never delete the persistent volume or use `docker compose down -v`.
4. Restore with PostgreSQL 17 `pg_restore --clean --if-exists --no-owner` only after confirming the target DB. Bring backend back up and verify `/api/health`, match summary, latest sequence, simulator progress and WSS replay.

## Failure handling

- **Container exits:** inspect `docker compose ps` and bounded logs, then restart the affected container. Keep `postgres-data` intact. Check health before restarting dependents.
- **VM reboot:** systemd enables the stack; Docker restarts the app containers. Verify DNS, TLS, health and delivery progression after boot.
- **PostgreSQL unavailable:** do not reset/recreate data. Check provider status and credentials, then restore connectivity. The demo simulator and outbox dispatcher retry storage access with a bounded 3–30 second backoff; the simulator does not generate catch-up deliveries. Restart the backend only if the service does not recover after the database is reachable. Replay uses persisted sequences.
- **Render cold start:** the browser shows a recovery banner, retries match bootstrap after transient connection/server errors, and reconnects `/ws` using the last applied sequence. Confirm latest REST sequence and replay continuity after recovery.
- **Cloud capacity or account unavailable:** there is no proven zero-cost failover host. Restore public service only on a previously reviewed always-on resource; local laptop hosting is not equivalent to the requirement.

## Release gate

Oracle lists Always Free limits, but free status does not mean continuous uptime. Account eligibility, regional capacity, idle-instance reclamation, service outages, storage limits, network/DNS, maintenance, and external monitor availability remain risks. Do not claim guaranteed 100% uptime. Mark the availability requirement met only after a public HTTPS/WSS deployment passes external checks, reboot/recovery, independent DB backup/restore, and monitoring evidence exists, and keep evidence through 2027-02-01 18:29 UTC.
