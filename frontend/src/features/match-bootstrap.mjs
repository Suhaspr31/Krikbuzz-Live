export async function loadMatchBootstrap(matchId, api) {
  const match = await api.match(matchId)
  let cursor = Math.max(0, match.latestSeq - 100)
  const balls = []

  for (let pageNo = 0; pageNo < 2; pageNo += 1) {
    const page = await api.balls(matchId, cursor)
    balls.push(...page.balls)
    if (!page.hasMore || page.nextSince <= cursor) break
    cursor = page.nextSince
  }

  const latestBall = balls.at(-1)
  return {
    match,
    seed: {
      balls: balls.slice(-100),
      seq: Math.max(match.latestSeq, latestBall?.seq ?? 0),
      cycle: Math.max(match.cycle, latestBall?.cycle ?? 0),
    },
  }
}
