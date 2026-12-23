import type { BallEvent, ChatMessage } from '../api/types'
export interface FeedValue { balls: BallEvent[]; seq: number; cycle: number }
export function parseBallEvent(value: unknown): BallEvent | null
export function parseChatMessage(value: unknown): ChatMessage | null
export function applyBallEvent(feed: FeedValue, event: BallEvent): { kind: 'duplicate' | 'gap' | 'stale-cycle'; feed: FeedValue } | { kind: 'applied'; feed: FeedValue }
export function mergeChatMessages(current: ChatMessage[], incoming: ChatMessage[]): ChatMessage[]
export function reconnectDelay(attempt: number, random?: () => number): number
