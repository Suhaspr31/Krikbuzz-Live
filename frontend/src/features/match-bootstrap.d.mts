import type { BallEvent, BallPage, MatchSummary } from '../api/types'
import type { BallSeed } from '../realtime/useBallFeed'

export function loadMatchBootstrap(
  matchId: string,
  api: {
    match: (id: string) => Promise<MatchSummary>
    balls: (id: string, since: number) => Promise<BallPage>
  },
): Promise<{ match: MatchSummary; seed: BallSeed & { balls: BallEvent[] } }>
