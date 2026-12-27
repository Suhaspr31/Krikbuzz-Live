# Layerbase PostgreSQL integration

## Compatibility status

The application keeps local PostgreSQL 17 as the default. Spring Boot 4.2.1 manages Flyway 12.11.0 and pgJDBC 42.7.15. The project already declares both `spring-boot-starter-flyway` and `org.flywaydb:flyway-database-postgresql`; the PostgreSQL module is required by Flyway's modular database support. No Flyway or JDBC version override was added. [Spring Boot 4.2.1 dependency management](https://github.com/spring-projects/spring-boot/blob/v4.2.1/platform/spring-boot-dependencies/build.gradle)

Redgate's current PostgreSQL support page lists PostgreSQL 18 as its latest verified server version, not PostgreSQL 19. PostgreSQL 19 is an official release, but PG19 compatibility is not yet confirmed by Flyway's published verified-version list. Therefore the stack must be tested with Flyway 12.11.0 against a disposable PostgreSQL 19 instance before any production migration. [Flyway PostgreSQL support](https://documentation.red-gate.com/flyway/reference/database-driver-reference/postgresql-database) · [PostgreSQL 19 release](https://www.postgresql.org/docs/19/release-19.html)

Migration review: V1 uses UUID, `TIMESTAMPTZ`, `JSONB`, foreign keys, checks, indexes, and standard PostgreSQL DDL; V2 adds UUID lease state and a timestamp; V3 adds a state column, backfill, check constraint, and partial index; V4 uses `row_number()`, `gen_random_uuid()`, uniqueness/check constraints, and an index. These are long-supported PostgreSQL features and contain no PG17-only syntax identified in source review. This is a source review, not execution evidence. The PostgreSQL 19 change notes should be checked for behavior changes before applying any migration to a hosted database.

## Profile and environment variables

Activate the separate profile with `SPRING_PROFILES_ACTIVE=layerbase`. This profile does not change the local PostgreSQL 17 configuration. The app datasource uses `DATABASE_URL` when provided; otherwise it builds a JDBC URL from these variables:

| Variable | Meaning |
|---|---|
| `LAYERBASE_PG_HOST` | Direct PostgreSQL hostname from Layerbase Quick Connect |
| `LAYERBASE_PG_PORT` | Direct connection port; default in profile is `23408` |
| `LAYERBASE_PG_DATABASE` | Database name; expected here `krikbuzz_live` |
| `LAYERBASE_PG_SSLMODE` | Defaults to `verify-full`; may be set to `require` only if the Java trust chain cannot be validated and the risk is accepted |
| `DATABASE_URL` | Optional complete JDBC URL override; must include an explicit SSL mode |
| `DATABASE_USERNAME` | Application database role |
| `DATABASE_PASSWORD` | Application role password; secret-store only |
| `DB_POOL_MAXIMUM_SIZE` | Hikari maximum pool size; default `4` |
| `DB_POOL_MINIMUM_IDLE` | Hikari minimum idle connections; default `0` |
| `DB_CONNECTION_TIMEOUT_MS` | Pool acquisition timeout; default `30000` |
| `DB_VALIDATION_TIMEOUT_MS` | Connection validation timeout; default `5000` |
| `DB_INITIALIZATION_FAIL_TIMEOUT_MS` | Bounded initial pool connection wait; default `45000` |
| `DB_IDLE_TIMEOUT_MS` | Idle connection retirement; default `60000` |
| `DB_MAX_LIFETIME_MS` | Maximum connection lifetime; default `300000` |
| `FLYWAY_ENABLED` | Defaults to `false` in this profile; only set true for a reviewed migration operation |
| `FLYWAY_DATABASE_URL` | Optional separate direct JDBC URL for Flyway migration access |
| `FLYWAY_DATABASE_USERNAME` | Optional separate migration role |
| `FLYWAY_DATABASE_PASSWORD` | Optional migration-role password; secret-store only |
| `FLYWAY_CONNECT_RETRIES` | Retry count when Flyway cannot initially connect; default `6` |
| `FLYWAY_CONNECT_RETRIES_INTERVAL` | Flyway retry interval cap; default `5s` |

No passwords or full JDBC URLs belong in Git, command history, logs, screenshots, or issue reports. Supply credentials using the Render secret environment UI. Keep the password separate from the JDBC URL. The current profile defaults to the direct Layerbase endpoint because migration operations should not use a transaction pooler.

The profile keeps Hibernate in `validate` mode. Flyway is deliberately off by default so merely selecting the profile cannot alter Layerbase. The Hikari pool waits for a bounded initial connection and uses a 30-second pool acquisition timeout; Flyway has a separate bounded connection retry when deliberately enabled. These settings help with a waking database but do not retry the whole Spring application indefinitely: startup can still fail after the configured window. Render may restart a failed service; verify its restart behavior and avoid restart loops by confirming Layerbase is awake and reachable.

## TLS modes

Layerbase says PostgreSQL TLS is required and on by default. `sslmode=require` encrypts the session but accepts any server certificate, so it does not authenticate the server hostname. `sslmode=verify-full` validates the trust chain and checks that the certificate hostname matches the connection hostname. Prefer `verify-full`; Layerbase documents publicly trusted certificates and `verify-full` support. The profile explicitly uses pgJDBC's `DefaultJavaSSLFactory` so the JDK truststore can validate Layerbase's public CA chain while pgJDBC checks the hostname. If validation fails, diagnose the CA/trust chain rather than silently changing to `require`. Any `DATABASE_URL` or `FLYWAY_DATABASE_URL` override must retain `sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory`. [Layerbase PostgreSQL connection guide](https://layerbase.com/docs/cloud/connecting/postgresql) · [pgJDBC SSL modes](https://jdbc.postgresql.org/documentation/ssl/) · [pgJDBC DefaultJavaSSLFactory](https://jdbc.postgresql.org/documentation/publicapi/org/postgresql/ssl/DefaultJavaSSLFactory.html)

## Local validation without touching Layerbase

Run unit tests and the normal Testcontainers suite only against local disposable PostgreSQL. To check the migration set specifically against PostgreSQL 19, run the existing migration integration test against a disposable `postgres:19` container after Docker is available. Do not point Testcontainers or local Spring configuration at the Layerbase host. Do not run `clean`, `repair`, `baseline`, or `migrate` against Layerbase during this compatibility check.

## Explicit remote read-only check

Remote access is intentionally not performed by this task. If the owner chooses to verify basic connectivity, use the direct host and enter the password only at the interactive prompt. Set variables locally from the Layerbase dashboard without echoing their values, then run:

```powershell
$env:PGSSLMODE = 'verify-full'
$env:PGSSLROOTCERT = 'system'
psql -W -h $env:LAYERBASE_PG_HOST -p $env:LAYERBASE_PG_PORT `
  -U $env:DATABASE_USERNAME -d $env:LAYERBASE_PG_DATABASE `
  -v ON_ERROR_STOP=1 -c "SELECT current_database(), current_user, current_setting('server_version'); SELECT ssl, version, cipher FROM pg_stat_ssl WHERE pid = pg_backend_pid();"
```

This is a read-only connection check. `-W` prompts without putting the password in the command line. Do not use a URI containing a password. Keep output private if it includes host/account identifiers.

To inspect migration state without changing it, first check whether the history table exists:

```powershell
psql -W -h $env:LAYERBASE_PG_HOST -p $env:LAYERBASE_PG_PORT `
  -U $env:DATABASE_USERNAME -d $env:LAYERBASE_PG_DATABASE `
  -v ON_ERROR_STOP=1 -c "SELECT to_regclass('public.flyway_schema_history') AS history_table;"
```

Only if it exists, query the recorded migration order and success state:

```powershell
psql -W -h $env:LAYERBASE_PG_HOST -p $env:LAYERBASE_PG_PORT `
  -U $env:DATABASE_USERNAME -d $env:LAYERBASE_PG_DATABASE `
  -v ON_ERROR_STOP=1 -c "SELECT installed_rank, version, description, success FROM public.flyway_schema_history ORDER BY installed_rank;"
```

Before any migration authorization, take and verify a provider backup, confirm the intended database name and role, inspect `flyway_schema_history` read-only (if present), compare expected versions/checksums, and test the exact migration set on an isolated PostgreSQL 19 clone. If Layerbase supports a branch/clone, create a disposable copy and do migration testing there. Stop if existing schema history is absent, unexpected, failed, or differs from the repository. Do not baseline, repair, clean, reset, or run migration against the live database as a diagnostic step. A separate explicit approval is required before any live migration.

## Render and Cloudflare Pages follow-up

For Render, set the repository root as the Docker build context and `backend/Dockerfile` as the Dockerfile path; the Dockerfile copies `backend/...` paths from the repository root. Configure backend environment variables from its secret UI, set `SPRING_PROFILES_ACTIVE=layerbase`, set exact `CORS_ALLOWED_ORIGINS` and `WEBSOCKET_ALLOWED_ORIGINS` to the deployed Pages origin, and ensure WebSocket upgrades work. The shared `server.port` config now uses `SERVER_PORT`, then Render's `PORT`, then 8080. Keep `DATABASE_URL` on the direct Layerbase JDBC URL with `sslmode=verify-full`; Render's free service may sleep, so cold-start and Layerbase wake behavior need a live test. Render environment values are not committed.

The backend image limits Java heap to 256 MiB, metaspace to 160 MiB, and code cache to 48 MiB, with Serial GC, to leave native/process memory within Render Free's 512 MiB service limit. This is a conservative cap, not a successful memory-fit measurement. Capture actual peak RSS and startup behavior in a 512 MiB container before deployment; the Spring/JPA context may need a larger service if these caps cause startup failure or OOM.

For Cloudflare Pages, use the monorepo root as the repository root, `frontend` as the build root, `npm run build` as the build command, and `dist` as the build output directory. Set `VITE_API_BASE_URL` to the Render HTTPS origin and `VITE_WS_BASE_URL` to the corresponding `wss://` origin. These variables are public browser configuration, never credentials. Verify CORS, WebSocket origin allowlist, `/api/health`, authenticated flows, and reconnect/replay after deployment.

Neither service has been configured or deployed by this change. Their current plan limits, sleep behavior, custom-domain support, WebSocket behavior, retention, and costs must be verified in the provider dashboards before claiming availability.
