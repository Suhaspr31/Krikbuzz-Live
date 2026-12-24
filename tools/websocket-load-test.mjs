#!/usr/bin/env node
// Node 22+ provides the browser-compatible WebSocket API without paid packages.
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";

const DEFAULTS = Object.freeze({
  ws: "ws://localhost:8080/ws",
  match: "demo",
  clients: 50,
  seconds: 10,
  start: "latest",
  timeoutMs: 15_000,
  offlineSeconds: 2,
});

function parseArgs(argv) {
  const values = { ...DEFAULTS };
  for (let i = 0; i < argv.length; i++) {
    const key = argv[i];
    if (key === "--help") return { help: true, values };
    if (!key.startsWith("--")) throw new Error(`Unexpected argument: ${key}`);
    if (i + 1 >= argv.length || argv[i + 1].startsWith("--")) throw new Error(`Missing value for ${key}`);
    const name = key.slice(2);
    if (!(name in values)) throw new Error(`Unknown option ${key}`);
    values[name] = argv[++i];
  }
  values.clients = Number(values.clients);
  values.seconds = Number(values.seconds);
  values.timeoutMs = Number(values.timeoutMs);
  values.offlineSeconds = Number(values.offlineSeconds);
  if (!Number.isInteger(values.clients) || values.clients < 1 || values.clients > 100) throw new Error("--clients must be an integer from 1 to 100");
  if (!Number.isInteger(values.seconds) || values.seconds < 1 || values.seconds > 300) throw new Error("--seconds must be an integer from 1 to 300");
  if (!Number.isInteger(values.timeoutMs) || values.timeoutMs < 100 || values.timeoutMs > 300_000) throw new Error("--timeoutMs must be an integer from 100 to 300000");
  if (!Number.isInteger(values.offlineSeconds) || values.offlineSeconds < 1 || values.offlineSeconds > 120) throw new Error("--offlineSeconds must be an integer from 1 to 120");
  if (!(values.start === "latest" || values.start === "historical" || (/^\d+$/.test(String(values.start)) && Number.isSafeInteger(Number(values.start))))) {
    throw new Error("--start must be latest, historical, or a nonnegative sequence number");
  }
  const wsUrl = new URL(values.ws);
  if (wsUrl.protocol !== "ws:" && wsUrl.protocol !== "wss:") throw new Error("--ws must use ws:// or wss://");
  return { help: false, values, wsUrl };
}

const delay = ms => new Promise(resolve => setTimeout(resolve, ms));

function restOrigin(wsUrl) {
  return `${wsUrl.protocol === "wss:" ? "https:" : "http:"}//${wsUrl.host}`;
}

async function fetchLatestSequence(restBase, matchId, fetchImpl = fetch, timeoutMs = 15_000) {
  const hasDeliveryAfter = async cursor => {
    const url = new URL(`/api/matches/${encodeURIComponent(matchId)}/balls`, restBase);
    url.searchParams.set("since", cursor.toString());
    url.searchParams.set("limit", "1");
    const response = await fetchImpl(url, { signal: AbortSignal.timeout(timeoutMs) });
    if (!response.ok) throw new Error(`REST cursor check failed: HTTP ${response.status} for ${url}`);
    const page = await response.json();
    if (!Array.isArray(page.balls)) {
      throw new Error(`REST cursor response is invalid: ${JSON.stringify(page)}`);
    }
    return page.balls.length > 0;
  };

  if (!(await hasDeliveryAfter(0n))) return 0;
  let lower = 0n;
  let upper = 1n;
  const maxLong = 9_223_372_036_854_775_807n;
  while (upper < maxLong && await hasDeliveryAfter(upper)) {
    lower = upper;
    upper = upper * 2n > maxLong ? maxLong : upper * 2n;
  }
  while (lower + 1n < upper) {
    const middle = (lower + upper) / 2n;
    if (await hasDeliveryAfter(middle)) lower = middle;
    else upper = middle;
  }
  return Number(upper);
}

export class Spectator {
  constructor(index, matchId, WebSocketImpl = globalThis.WebSocket) {
    if (!WebSocketImpl) throw new Error("Node.js 22 or newer with global WebSocket is required");
    this.index = index;
    this.matchId = matchId;
    this.WebSocketImpl = WebSocketImpl;
    this.socket = null;
    this.last = 0;
    this.sequences = new Set();
    this.duplicates = 0;
    this.gaps = [];
    this.latencies = [];
    this.invalidMessages = 0;
    this.invalidTimestamps = 0;
    this.lastMessageAt = null;
    this.phase = "created";
    this.successfulHandshakes = 0;
    this.closeEvents = [];
    this.waiters = new Set();
    this.connectState = null;
    this.socketListeners = null;
  }

  setPhase(phase) { this.phase = phase; }

  connect(wsUrl, cursor = this.last, timeoutMs = 10_000) {
    if (this.socket && this.socket.readyState !== this.WebSocketImpl.CLOSED) {
      return Promise.reject(new Error(`client ${this.index} cannot reconnect before its previous socket closes`));
    }
    this.last = cursor;
    const url = new URL(wsUrl);
    url.searchParams.set("matchId", this.matchId);
    url.searchParams.set("since", String(cursor));
    const socket = new this.WebSocketImpl(url);
    this.socket = socket;
    this.phase = "handshake";

    return new Promise((resolve, reject) => {
      let settled = false;
      const cleanupHandshake = () => {
        clearTimeout(timer);
        socket.removeEventListener("open", onOpen);
        this.connectState = null;
      };
      const fail = error => {
        if (settled) return;
        settled = true;
        cleanupHandshake();
        reject(error);
      };
      const onOpen = () => {
        if (settled) return;
        settled = true;
        cleanupHandshake();
        this.successfulHandshakes++;
        this.phase = "connected";
        resolve();
      };
      const onError = () => {
        const error = new Error(`client ${this.index} WebSocket error during ${this.phase}`);
        this.rejectWaiters(error);
        fail(error);
      };
      const onClose = event => {
        this.closeEvents.push({ code: event.code, reason: event.reason ?? "", phase: this.phase, at: Date.now() });
        this.rejectWaiters(new Error(`client ${this.index} socket closed (${event.code}: ${event.reason ?? "no reason"}) during ${this.phase}`));
        fail(new Error(`client ${this.index} handshake closed (${event.code}: ${event.reason ?? "no reason"})`));
        this.phase = "closed";
        this.detachSocketListeners(socket);
      };
      const onMessage = event => this.receive(event.data);
      const timer = setTimeout(() => fail(new Error(`client ${this.index} handshake timeout after ${timeoutMs}ms`)), timeoutMs);
      this.connectState = { reject: fail };
      this.socketListeners = { socket, onError, onClose, onMessage };
      socket.addEventListener("open", onOpen);
      socket.addEventListener("error", onError);
      socket.addEventListener("close", onClose);
      socket.addEventListener("message", onMessage);
    });
  }

  receive(raw) {
    let event;
    try {
      const data = typeof raw === "string" ? raw : raw?.toString?.();
      event = JSON.parse(data);
    } catch {
      this.invalidMessages++;
      return;
    }
    if (event?.type !== "ball" || event.matchId !== this.matchId || !Number.isSafeInteger(event.seq) || event.seq < 1) {
      this.invalidMessages++;
      return;
    }
    this.lastMessageAt = Date.now();
    if (this.sequences.has(event.seq)) this.duplicates++;
    if (!this.sequences.has(event.seq) && event.seq > this.last + 1) this.gaps.push([this.last + 1, event.seq - 1]);
    this.sequences.add(event.seq);
    this.last = Math.max(this.last, event.seq);
    if (event.createdAt != null) {
      const createdAt = Date.parse(event.createdAt);
      if (Number.isFinite(createdAt)) this.latencies.push(Date.now() - createdAt);
      else this.invalidTimestamps++;
    } else this.invalidTimestamps++;
    this.resolveSatisfiedWaiters();
  }

  waitFor(sequence, timeoutMs = 15_000) {
    if (this.sequences.has(sequence) || sequence <= this.last) return Promise.resolve();
    if (!this.socket || this.socket.readyState !== this.WebSocketImpl.OPEN) {
      return Promise.reject(new Error(`client ${this.index} is not connected while waiting for seq ${sequence}`));
    }
    return new Promise((resolve, reject) => {
      const waiter = { sequence, resolve, reject, timer: null };
      const cleanup = () => {
        clearTimeout(waiter.timer);
        this.waiters.delete(waiter);
      };
      waiter.resolve = () => { cleanup(); resolve(); };
      waiter.reject = error => { cleanup(); reject(error); };
      waiter.timer = setTimeout(() => waiter.reject(new Error(`client ${this.index} timed out after ${timeoutMs}ms waiting for seq ${sequence}; last=${this.last}; phase=${this.phase}`)), timeoutMs);
      this.waiters.add(waiter);
    });
  }

  resolveSatisfiedWaiters() {
    for (const waiter of this.waiters) if (this.sequences.has(waiter.sequence)) waiter.resolve();
  }

  rejectWaiters(error) {
    for (const waiter of [...this.waiters]) waiter.reject(error);
  }

  detachSocketListeners(socket) {
    if (!this.socketListeners || this.socketListeners.socket !== socket) return;
    socket.removeEventListener("error", this.socketListeners.onError);
    socket.removeEventListener("close", this.socketListeners.onClose);
    socket.removeEventListener("message", this.socketListeners.onMessage);
    this.socketListeners = null;
  }

  close(code = 1000, reason = "load test phase complete", timeoutMs = 1500) {
    const socket = this.socket;
    if (!socket || socket.readyState === this.WebSocketImpl.CLOSED) {
      this.rejectWaiters(new Error(`client ${this.index} socket is closed`));
      return Promise.resolve();
    }
    this.phase = "closing";
    this.rejectWaiters(new Error(`client ${this.index} intentionally disconnected during ${this.phase}`));
    return new Promise(resolve => {
      let done = false;
      const finish = () => {
        if (done) return;
        done = true;
        clearTimeout(timer);
        socket.removeEventListener("close", onClose);
        this.phase = "closed";
        resolve();
      };
      const onClose = () => finish();
      const timer = setTimeout(finish, timeoutMs);
      socket.addEventListener("close", onClose);
      try {
        if (socket.readyState === this.WebSocketImpl.CONNECTING) socket.close();
        else if (socket.readyState === this.WebSocketImpl.OPEN) socket.close(code, reason);
        else finish();
      } catch { finish(); }
    });
  }

  diagnostics() {
    const sinceLastMessageMs = this.lastMessageAt == null ? null : Date.now() - this.lastMessageAt;
    return {
      index: this.index,
      phase: this.phase,
      successfulHandshakes: this.successfulHandshakes,
      connected: this.socket?.readyState === this.WebSocketImpl.OPEN,
      receivedEvents: this.sequences.size,
      lastSequence: this.last,
      duplicates: this.duplicates,
      gaps: this.gaps,
      invalidMessages: this.invalidMessages,
      invalidTimestamps: this.invalidTimestamps,
      sinceLastMessageMs,
      closeEvents: this.closeEvents,
      pendingWaiters: this.waiters.size,
    };
  }
}

function percentile(values, p) {
  if (!values.length) return null;
  return values[Math.min(values.length - 1, Math.ceil(p * values.length) - 1)];
}

function exactRange(startExclusive, endInclusive) {
  const expected = [];
  for (let sequence = startExclusive + 1; sequence <= endInclusive; sequence++) expected.push(sequence);
  return expected;
}

function assertSameExpectedRange(spectators, expected) {
  if (expected.length === 0) throw new Error("benchmark received zero new events; refusing to report success");
  for (const client of spectators) {
    if (client.duplicates !== 0 || client.gaps.length !== 0) {
      throw new Error(`client ${client.index} sequence integrity failed: duplicates=${client.duplicates}, gaps=${JSON.stringify(client.gaps)}`);
    }
    const actual = [...client.sequences].filter(sequence => sequence > expected[0] - 1 && sequence <= expected.at(-1)).sort((a, b) => a - b);
    if (JSON.stringify(actual) !== JSON.stringify(expected)) {
      throw new Error(`client ${client.index} received ${actual.length}/${expected.length} expected sequences; first=${actual[0] ?? "none"}, last=${actual.at(-1) ?? "none"}`);
    }
  }
}

export async function runBenchmark(options = {}) {
  const parsed = options.values ? { values: options.values, wsUrl: options.wsUrl ?? new URL(options.values.ws) } : parseArgs(options.argv ?? process.argv.slice(2));
  const values = parsed.values;
  const wsUrl = parsed.wsUrl;
  const restBase = restOrigin(wsUrl);
  const fetchImpl = options.fetchImpl ?? fetch;
  const WebSocketImpl = options.WebSocketImpl ?? globalThis.WebSocket;
  const wait = options.delay ?? delay;
  const spectators = Array.from({ length: values.clients }, (_, index) => new Spectator(index, values.match, WebSocketImpl));
  let latestRestSequence = null;
  let currentPhase = "baseline";
  let currentTimeoutMs = values.timeoutMs;
  const started = process.hrtime.bigint();
  const readLatest = async () => {
    latestRestSequence = await fetchLatestSequence(restBase, values.match, fetchImpl, values.timeoutMs);
    return latestRestSequence;
  };

  try {
    const baseline = values.start === "historical" ? 0 : values.start === "latest" ? await readLatest() : Number(values.start);
    for (const client of spectators) client.setPhase("handshake");

    currentPhase = "initial handshake";
    currentTimeoutMs = Math.min(values.timeoutMs, 30_000);
    await Promise.all(spectators.map(client => client.connect(wsUrl, baseline, currentTimeoutMs)));

    currentPhase = "live delivery window";
    for (const client of spectators) client.setPhase(currentPhase);
    await wait(values.seconds * 1000);
    let target = await readLatest();
    if (target <= baseline) throw new Error(`no new delivery during ${values.seconds}s live window (baseline=${baseline}, latest=${target})`);

    currentPhase = "initial live delivery";
    for (const client of spectators) client.setPhase(currentPhase);
    await Promise.all(spectators.map(client => client.waitFor(target, values.timeoutMs)));

    const reconnecting = spectators.slice(0, Math.min(5, values.clients));
    currentPhase = "disconnect selected clients";
    await Promise.all(reconnecting.map(client => client.close(1000, "benchmark reconnect phase")));

    currentPhase = "offline advancement";
    for (const client of reconnecting) client.setPhase(currentPhase);
    await wait(values.offlineSeconds * 1000);
    const offlineTarget = await readLatest();
    if (offlineTarget <= target) throw new Error(`simulator did not advance while ${reconnecting.length} clients were offline (before=${target}, after=${offlineTarget})`);

    currentPhase = "reconnect handshake";
    await Promise.all(reconnecting.map(client => client.connect(wsUrl, client.last, currentTimeoutMs)));
    currentPhase = "reconnect replay";
    for (const client of reconnecting) client.setPhase(currentPhase);
    await Promise.all(reconnecting.map(client => client.waitFor(offlineTarget, values.timeoutMs)));

    currentPhase = "final fan-out";
    for (const client of spectators) client.setPhase(currentPhase);
    const finalTarget = await readLatest();
    if (finalTarget <= baseline) throw new Error(`final REST sequence ${finalTarget} did not advance beyond baseline ${baseline}`);
    await Promise.all(spectators.map(client => client.waitFor(finalTarget, values.timeoutMs)));

    currentPhase = "sequence integrity";
    const expected = exactRange(baseline, finalTarget);
    assertSameExpectedRange(spectators, expected);
    const eventReceivers = spectators.filter(client => client.sequences.size > 0).length;
    if (eventReceivers !== values.clients) throw new Error(`only ${eventReceivers}/${values.clients} clients received an event`);
    const validLatencies = spectators.flatMap(client => client.latencies).sort((a, b) => a - b);
    const elapsedMs = Number((process.hrtime.bigint() - started) / 1_000_000n);
    const fanoutFrames = expected.length * values.clients;
    const summary = {
      success: true,
      clients: values.clients,
      startMode: String(values.start),
      successfulWebSocketHandshakes: spectators.reduce((sum, client) => sum + client.successfulHandshakes, 0),
      reconnects: Math.min(5, values.clients),
      clientsReceivingAtLeastOneEvent: eventReceivers,
      baselineSequence: baseline,
      finalSequence: finalTarget,
      expectedEventsPerClient: expected.length,
      expectedFanoutFrames: fanoutFrames,
      fanoutFramesPerSecond: elapsedMs > 0 ? Number((fanoutFrames * 1000 / elapsedMs).toFixed(2)) : null,
      clientSequenceGaps: 0,
      duplicateEvents: 0,
      invalidMessages: spectators.reduce((sum, client) => sum + client.invalidMessages, 0),
      recordCreationToReceiptLatencyMs: {
        samples: validLatencies.length,
        p50: percentile(validLatencies, 0.5),
        p95: percentile(validLatencies, 0.95),
        timestampField: "createdAt",
        note: "createdAt precedes transaction commit; this is not commit-to-receipt latency",
      },
      commitToReceiptLatency: "unavailable; no commit timestamp is published",
      resourceConsumption: "not measured; process and database CPU/RSS/pool metrics are not instrumented by this harness",
      elapsedMs,
    };
    return { summary, spectators, latestRestSequence };
  } catch (failure) {
    const error = failure instanceof Error ? failure : new Error(String(failure));
    const diagnostics = spectators.map(client => client.diagnostics());
    const connectedClients = diagnostics.filter(client => client.connected).length;
    const eventReceivers = diagnostics.filter(client => client.receivedEvents > 0).length;
    const clientSequences = diagnostics.map(client => client.lastSequence);
    const closeCounts = new Map();
    for (const client of diagnostics) for (const event of client.closeEvents) {
      const key = `${event.code}: ${event.reason || "no reason"}`;
      closeCounts.set(key, (closeCounts.get(key) ?? 0) + 1);
    }
    error.benchmarkDiagnostics = {
      failure: error.message,
      failureCause: error.cause ? `${error.cause.code ? `${error.cause.code}: ` : ""}${error.cause.message ?? String(error.cause)}` : null,
      phase: currentPhase,
      timeoutDurationMs: currentTimeoutMs,
      successfulWebSocketHandshakes: diagnostics.reduce((sum, client) => sum + client.successfulHandshakes, 0),
      connectedClients,
      clientsReceivingAtLeastOneBallEvent: eventReceivers,
      latestRestSequence,
      minWebSocketClientSequence: clientSequences.length ? Math.min(...clientSequences) : null,
      maxWebSocketClientSequence: clientSequences.length ? Math.max(...clientSequences) : null,
      maxTimeSinceLastMessageMs: diagnostics.reduce((max, client) => client.sinceLastMessageMs == null ? max : Math.max(max ?? 0, client.sinceLastMessageMs), null),
      closeCodesAndReasons: [...closeCounts].map(([close, clients]) => ({ close, clients })),
      invalidMessageCount: diagnostics.reduce((sum, client) => sum + client.invalidMessages, 0),
      affectedClients: diagnostics.filter(client => client.duplicates || client.gaps.length || client.invalidMessages || client.closeEvents.length || client.pendingWaiters),
    };
    throw error;
  } finally {
    await Promise.all(spectators.map(client => client.close(1000, "benchmark finished")));
  }
}

function usage() {
  return "Usage: node tools/websocket-load-test.mjs [--ws ws://localhost:8080/ws] [--match demo] [--clients 50] [--seconds 10] [--start latest|historical|SEQ] [--timeoutMs 15000] [--offlineSeconds 2]";
}

async function main(argv) {
  try {
    const parsed = parseArgs(argv);
    if (parsed.help) {
      console.log(usage());
      return;
    }
    const result = await runBenchmark(parsed);
    console.log(JSON.stringify(result.summary, null, 2));
  } catch (failure) {
    console.error(JSON.stringify(failure.benchmarkDiagnostics ?? {
      failure: failure.message,
      phase: "argument parsing or setup",
      timeoutDurationMs: null,
    }, null, 2));
    process.exitCode = 1;
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) await main(process.argv.slice(2));
