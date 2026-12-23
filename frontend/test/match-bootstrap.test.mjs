import test from 'node:test'
import assert from 'node:assert/strict'
import { loadMatchBootstrap } from '../src/features/match-bootstrap.mjs'

const summary = { id: 'demo', status: 'LIVE', homeTeam: 'Home', awayTeam: 'Away', cycle: 2, innings: 1,
  runs: 24, wickets: 1, overs: 3, balls: 4, runRate: 6, striker: null, nonStriker: null, latestSeq: 204 }
const event = (seq, cycle = 2) => ({ seq, cycle, innings: 1 })

test('bootstraps score and recent balls from latestSeq, retaining the current cursor', async () => {
  const calls = []
  const result = await loadMatchBootstrap('demo', {
    async match(id) { assert.equal(id, 'demo'); return summary },
    async balls(id, since) {
      calls.push([id, since])
      return { balls: [event(since + 1), event(since + 2)], nextSince: since + 2, hasMore: false }
    },
  })

  assert.deepEqual(calls, [['demo', 104]])
  assert.equal(result.match, summary)
  assert.equal(result.seed.seq, 204)
  assert.equal(result.seed.cycle, 2)
  assert.deepEqual(result.seed.balls.map((ball) => ball.seq), [105, 106])
})

test('propagates bootstrap request failures so the workspace can replace its skeleton with an error', async () => {
  await assert.rejects(loadMatchBootstrap('demo', {
    async match() { throw new Error('backend unavailable') },
    async balls() { throw new Error('should not be called') },
  }), /backend unavailable/)
})
