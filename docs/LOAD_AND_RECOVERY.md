# Load and Recovery Scenarios

## Bounded live fan-out

Run the backend with the demo simulator enabled and use a disposable or public test match. The harness defaults to `--start latest` so each client has a shared current cursor. `--start historical` is a separate replay-from-zero mode. Every phase has a timeout, reconnects five selected clients, checks persisted REST sequence ranges, and fails on duplicates, gaps or missing deliveries.

From the repository root, run sequentially:

```powershell
node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 10 --seconds 10 --timeoutMs 15000 --offlineSeconds 2 --start latest
node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 25 --seconds 10 --timeoutMs 15000 --offlineSeconds 2 --start latest
node tools/websocket-load-test.mjs --ws ws://localhost:8080/ws --match demo --clients 50 --seconds 10 --timeoutMs 15000 --offlineSeconds 2 --start latest
```

Record command, commit, host CPU/RAM, JVM max heap, DB mode, simulator interval, client count, `elapsedMs`, `expectedFanoutFrames`, `fanoutFramesPerSecond`, sequence range, p50/p95 `createdAt`-to-receipt and failure diagnostics. `createdAt` is written before commit, so it is not commit-to-receipt latency. The harness does not measure backend/database CPU, RSS or pool saturation; collect those separately before making a capacity claim.

A prior local 50-client run was reported with 250 expected fan-out frames, no reported gaps or duplicates, and p50/p95 near 100/248 ms from persisted record creation to receipt. This is operator-reported evidence, not a run reproduced in this documentation audit. It does not establish commit-to-receipt latency, resource consumption, multi-instance behavior, or production capacity. No verified 10- or 25-client measurements are recorded.

## Recovery coverage

- **Reconnect/replay:** automated in `tools/websocket-load-test.test.mjs` with a deterministic fake socket; live test is the harness above. PostgreSQL integration tests also check replay after a missed range.
- **Simulator rollover:** `SimulatorLeaseIntegrationTest.automaticSimulationContinuesOnNextCycleAfterCompletedCycle` previously passed in a focused Docker-backed class. Rerun with the full Testcontainers suite after KL-011C changes.
- **Application restart and database outage/recovery:** no verified end-to-end operational evidence exists. Validate only using an explicitly disposable DB: persist a delivery, restart the app process, verify REST latest sequence and replay; then interrupt DB access, confirm requests fail without corrupting state, restore the disposable DB, and verify recovery/replay. Do not use the developer's persistent Compose volume for fault injection.
- **Resource and uptime behavior:** no public host or monitoring is configured, so reboot recovery, external uptime, memory and database pool behavior are unmeasured.
