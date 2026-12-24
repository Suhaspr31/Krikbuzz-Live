import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { runBenchmark, Spectator } from "./websocket-load-test.mjs";

class FakeWebSocket {
  static CONNECTING = 0;
  static OPEN = 1;
  static CLOSING = 2;
  static CLOSED = 3;
  static instances = [];
  static history = [];
  static latest = 0;

  constructor(url) {
    this.url = String(url);
    this.readyState = FakeWebSocket.CONNECTING;
    this.listeners = new Map();
    FakeWebSocket.instances.push(this);
    queueMicrotask(() => {
      if (this.readyState !== FakeWebSocket.CONNECTING) return;
      this.readyState = FakeWebSocket.OPEN;
      this.emit("open", {});
      const cursor = Number(new URL(this.url).searchParams.get("since"));
      for (const event of FakeWebSocket.history) if (event.seq > cursor) this.message(event);
    });
  }

  addEventListener(type, listener) {
    if (!this.listeners.has(type)) this.listeners.set(type, new Set());
    this.listeners.get(type).add(listener);
  }

  removeEventListener(type, listener) { this.listeners.get(type)?.delete(listener); }
  emit(type, event) { for (const listener of [...(this.listeners.get(type) ?? [])]) listener(event); }
  message(event) { if (this.readyState === FakeWebSocket.OPEN) this.emit("message", { data: JSON.stringify(event) }); }

  close(code = 1000, reason = "") {
    if (this.readyState === FakeWebSocket.CLOSED) return;
    this.readyState = FakeWebSocket.CLOSED;
    queueMicrotask(() => this.emit("close", { code, reason }));
  }

  static reset() { FakeWebSocket.instances = []; FakeWebSocket.history = []; FakeWebSocket.latest = 0; }
  static deliver(seq) {
    FakeWebSocket.latest = seq;
    const event = { type: "ball", matchId: "demo", seq, createdAt: new Date().toISOString() };
    FakeWebSocket.history.push(event);
    for (const socket of FakeWebSocket.instances) socket.message(event);
  }
}

async function connectedSpectator(index = 0) {
  const spectator = new Spectator(index, "demo", FakeWebSocket);
  await spectator.connect(new URL("ws://localhost:8080/ws"), 0, 100);
  return spectator;
}

test("silent client wait rejects on its bounded timeout and cleans its waiter", async () => {
  const client = await connectedSpectator();
  await assert.rejects(client.waitFor(9, 25), /timed out after 25ms/);
  assert.equal(client.waiters.size, 0);
  const socket = client.socket;
  await client.close();
  assert.equal([...socket.listeners.values()].reduce((sum, listeners) => sum + listeners.size, 0), 0);
});

test("socket close rejects outstanding waits promptly and removes listeners", async () => {
  const client = await connectedSpectator();
  const waiting = client.waitFor(2, 5_000);
  client.socket.close(1011, "server stopped");
  await assert.rejects(waiting, /socket closed \(1011: server stopped\)/);
  assert.equal(client.waiters.size, 0);
  await client.close();
  assert.equal([...client.socket.listeners.values()].reduce((sum, listeners) => sum + listeners.size, 0), 0);
});

test("missing target sequence cannot be satisfied by a later event", async () => {
  const client = await connectedSpectator();
  const waiting = client.waitFor(2, 25);
  client.receive(JSON.stringify({ type: "ball", matchId: "demo", seq: 3, createdAt: new Date().toISOString() }));
  await assert.rejects(waiting, /timed out after 25ms/);
  assert.deepEqual(client.gaps, [[1, 2]]);
  assert.equal(client.waiters.size, 0);
  await client.close();
});

test("valid message resolves a waiter and close cleans all socket listeners", async () => {
  const client = await connectedSpectator();
  const waiting = client.waitFor(1, 100);
  client.receive(JSON.stringify({ type: "ball", matchId: "demo", seq: 1, createdAt: new Date().toISOString() }));
  await waiting;
  assert.equal(client.waiters.size, 0);
  assert.equal(client.sequences.has(1), true);
  const socket = client.socket;
  await client.close();
  assert.equal([...socket.listeners.values()].reduce((sum, listeners) => sum + listeners.size, 0), 0);
});

test("reconnect replays missing delivery and benchmark validates one exact event range", async () => {
  FakeWebSocket.reset();
  FakeWebSocket.latest = 10;
  let delayCount = 0;
  const { summary } = await runBenchmark({
    values: { ws: "ws://localhost:8080/ws", match: "demo", clients: 50, seconds: 1, start: "latest", timeoutMs: 100, offlineSeconds: 1 },
    wsUrl: new URL("ws://localhost:8080/ws"),
    WebSocketImpl: FakeWebSocket,
    fetchImpl: async url => {
      const cursor = BigInt(new URL(url).searchParams.get("since"));
      return { ok: true, json: async () => ({ balls: FakeWebSocket.latest > cursor ? [{ seq: Number(cursor + 1n) }] : [] }) };
    },
    delay: async () => {
      delayCount++;
      FakeWebSocket.deliver(10 + delayCount);
    },
  });
  assert.equal(summary.success, true);
  assert.equal(summary.successfulWebSocketHandshakes, 55);
  assert.equal(summary.baselineSequence, 10);
  assert.equal(summary.finalSequence, 12);
  assert.equal(summary.expectedEventsPerClient, 2);
  assert.equal(summary.clientsReceivingAtLeastOneEvent, 50);
  assert.equal(summary.expectedFanoutFrames, 100);
  assert.ok(summary.fanoutFramesPerSecond > 0);
  assert.match(summary.resourceConsumption, /not measured/);
});

test("invalid CLI invocation exits nonzero with actionable diagnostics", () => {
  const script = fileURLToPath(new URL("./websocket-load-test.mjs", import.meta.url));
  const result = spawnSync(process.execPath, [script, "--clients", "101"], { encoding: "utf8" });
  assert.equal(result.status, 1);
  assert.match(result.stderr, /--clients must be an integer from 1 to 100/);
  assert.match(result.stderr, /argument parsing or setup/);
});
