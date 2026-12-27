export type Role = 'FAN' | 'ADMIN'
export interface User { id: string; email: string; name: string; role: Role }
export interface AuthResponse { token: string; user: User }
export interface MatchSummary {
  id: string; status: string; homeTeam: string; awayTeam: string; cycle: number; innings: number
  runs: number; wickets: number; overs: number; balls: number; runRate: number
  striker: string | null; nonStriker: string | null; latestSeq: number
}
export interface BallEvent {
  type?: 'ball'; seq: number; matchId: string; cycle: number; innings: number; over: number; ball: number
  batterRuns: number; wideRuns: number; noBallRuns: number; byeRuns: number; legByeRuns: number
  totalRuns: number; legal: boolean; wicket: boolean; dismissal: string | null
  inningsRuns: number; wickets: number; legalBalls: number; createdAt: string
}
export interface BallPage { balls: BallEvent[]; nextSince: number; hasMore: boolean }
export interface ChatMessage {
  type: 'chat'; id: string; matchId: string; chatSeq: number; sender: string; text: string; createdAt: string
}
export interface ChatPage { matchId: string; limit: number; messages: ChatMessage[]; nextCursor: number | null }
export interface Prediction {
  id: string; matchId: string; cycle: number; innings: number; over: number; bucket: PredictionBucket
  createdAt: string; state: 'OPEN' | 'SETTLED' | 'VOID'; points: number | null; actualBucket: PredictionBucket | null
}
export interface PredictionWindow {
  matchId: string; cycle: number; innings: number; over: number; opensAt: string | null; closesAt: string | null
  open: boolean; secondsRemaining: number; status: 'OPEN' | 'OVER_ALREADY_STARTED' | 'OVER_IN_PROGRESS' | 'WINDOW_EXPIRED' | 'NO_ACTIVE_INNINGS'
}
export type PredictionBucket = '0-5' | '6-10' | '11+'
export interface LeaderboardEntry {
  rank: number; userId: string; name: string; points: number; predictionCount: number
  settledCount: number; correctPredictions: number; accuracyPercent: number | null
}
export interface Leaderboard { matchId: string; page: number; size: number; totalEntries: number; entries: LeaderboardEntry[] }
export interface MyLeaderboard {
  matchId: string; userId: string; rank: number | null; points: number; predictionCount: number
  settledCount: number; correctPredictions: number; accuracyPercent: number | null
}
export interface Commentary {
  deliveryId: string; seq: number; cycle: number; innings: number; over: number; ball: number
  status: 'PENDING' | 'READY' | 'FAILED'; commentary: string | null; source: 'AI' | 'FALLBACK' | null; deliveryCreatedAt: string
}
export interface CommentaryPage { matchId: string; limit: number; commentary: Commentary[]; nextCursor: number | null }
export interface AskResponse {
  answer: string; matchId: string; snapshotSeq: number; snapshotAt: string; source: 'DETERMINISTIC' | 'AI' | 'FALLBACK'; limitations: string[]
}
