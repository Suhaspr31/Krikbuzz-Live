export function parseBallEvent(value) {
  if (!record(value) || value.type !== 'ball' || typeof value.matchId !== 'string') return null
  const keys = ['seq', 'cycle', 'innings', 'over', 'ball', 'batterRuns', 'wideRuns', 'noBallRuns', 'byeRuns', 'legByeRuns', 'totalRuns', 'inningsRuns', 'wickets', 'legalBalls']
  if (!keys.every((key) => finite(value[key]))) return null
  if (typeof value.legal !== 'boolean' || typeof value.wicket !== 'boolean' || typeof value.createdAt !== 'string') return null
  if (value.dismissal !== null && typeof value.dismissal !== 'string') return null
  return value
}

export function parseChatMessage(value) {
  if (!record(value) || value.type !== 'chat' || typeof value.id !== 'string' || typeof value.matchId !== 'string' ||
      !finite(value.chatSeq) || typeof value.sender !== 'string' || typeof value.text !== 'string' || typeof value.createdAt !== 'string') return null
  return value
}

export function applyBallEvent(feed, event) {
  if (event.seq <= feed.seq) return { kind: 'duplicate', feed }
  if (event.seq !== feed.seq + 1) return { kind: 'gap', feed }
  if (event.cycle < feed.cycle) return { kind: 'stale-cycle', feed }
  return { kind: 'applied', feed: { seq: event.seq, cycle: Math.max(feed.cycle, event.cycle), balls: [...feed.balls, event].slice(-100) } }
}

export function mergeChatMessages(current, incoming) {
  const bySequence = new Map()
  for (const message of current) bySequence.set(message.chatSeq, message)
  for (const message of incoming) if (!bySequence.has(message.chatSeq)) bySequence.set(message.chatSeq, message)
  return [...bySequence.values()].sort((a, b) => a.chatSeq - b.chatSeq).slice(-100)
}

export function reconnectDelay(attempt, random = Math.random) {
  return Math.min(30_000, 750 * 2 ** Math.min(attempt, 5)) * (0.75 + random() * 0.5)
}

function record(value) { return typeof value === 'object' && value !== null }
function finite(value) { return typeof value === 'number' && Number.isFinite(value) }
