import test from 'node:test'
import assert from 'node:assert/strict'
import { applyBallEvent, mergeChatMessages, parseBallEvent, parseChatMessage, reconnectDelay } from '../src/realtime/protocol.mjs'

const ball = (seq, cycle = 1, matchId = 'demo') => ({
  type: 'ball', matchId, seq, cycle, innings: 1, over: 0, ball: seq, batterRuns: 0, wideRuns: 0,
  noBallRuns: 0, byeRuns: 0, legByeRuns: 0, totalRuns: 0, legal: true, wicket: false,
  dismissal: null, inningsRuns: 0, wickets: 0, legalBalls: seq, createdAt: '2026-12-23T00:00:00Z',
})
const chat = (chatSeq, id = `m${chatSeq}`) => ({ type: 'chat', id, matchId: 'demo', chatSeq, sender: 'Fan', text: 'Nice ball', createdAt: '2026-12-23T00:00:00Z' })

test('validates real ball envelope and rejects malformed sequence fields', () => {
  assert.equal(parseBallEvent(ball(1)).seq, 1)
  assert.equal(parseBallEvent({ ...ball(1), seq: '1' }), null)
  assert.equal(parseBallEvent({ ...ball(1), type: 'chat' }), null)
})
test('applies the next event once and ignores duplicate delivery sequence', () => {
  const empty = { balls: [], seq: 0, cycle: 1 }
  const applied = applyBallEvent(empty, ball(1))
  assert.equal(applied.kind, 'applied')
  assert.equal(applyBallEvent(applied.feed, ball(1)).kind, 'duplicate')
})
test('reports sequence gaps for REST resynchronization instead of skipping them', () => {
  assert.equal(applyBallEvent({ balls: [], seq: 3, cycle: 1 }, ball(5)).kind, 'gap')
})
test('rejects a stale cycle while allowing a newer cycle at the next sequence', () => {
  const state = { balls: [], seq: 8, cycle: 2 }
  assert.equal(applyBallEvent(state, ball(9, 1)).kind, 'stale-cycle')
  assert.equal(applyBallEvent(state, ball(9, 3)).kind, 'applied')
})
test('bounds ball history to one hundred events', () => {
  const history = Array.from({ length: 100 }, (_, i) => ball(i + 1))
  const result = applyBallEvent({ balls: history, seq: 100, cycle: 1 }, ball(101))
  assert.equal(result.feed.balls.length, 100)
  assert.equal(result.feed.balls[0].seq, 2)
})
test('validates chat frames and merges replay duplicates in sequence order', () => {
  assert.equal(parseChatMessage(chat(3)).chatSeq, 3)
  assert.equal(parseChatMessage({ ...chat(3), chatSeq: null }), null)
  assert.deepEqual(mergeChatMessages([chat(2), chat(3)], [chat(1), chat(2, 'duplicate')]).map((item) => item.chatSeq), [1, 2, 3])
})
test('reconnect delay grows with jitter and remains capped', () => {
  assert.equal(reconnectDelay(0, () => 0.5), 750)
  assert.ok(reconnectDelay(100, () => 1) <= 37_500)
})
