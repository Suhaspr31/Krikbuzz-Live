import type {
  AskResponse, AuthResponse, BallPage, ChatMessage, ChatPage, CommentaryPage,
  Leaderboard, MatchSummary, MyLeaderboard, Prediction, PredictionBucket, PredictionWindow,
} from './types'

const base = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '')

export class ApiError extends Error {
  constructor(message: string, readonly status: number, readonly retryAfter?: number) { super(message); this.name = 'ApiError' }
}

async function request<T>(path: string, init: RequestInit = {}, token?: string | null): Promise<T> {
  const headers = new Headers(init.headers)
  if (init.body) headers.set('Content-Type', 'application/json')
  if (token) headers.set('Authorization', `Bearer ${token}`)
  let response: Response
  try { response = await fetch(`${base}${path}`, { ...init, headers }) }
  catch { throw new ApiError('The match service could not be reached. Check the connection and try again.', 0) }
  if (!response.ok) {
    let message = `Request failed (${response.status}).`
    try {
      const body = await response.json() as { detail?: string; message?: string; code?: string }
      message = body.detail || body.message || body.code || message
    } catch { /* Keep the safe status message when the response is not JSON. */ }
    const retryAfter = Number(response.headers.get('Retry-After')) || undefined
    if (response.status === 401) message = 'Your session is missing or has expired. Sign in again to continue.'
    if (response.status === 403) message = 'Your account does not have permission for this action.'
    if (response.status === 409) message = message || 'This action conflicts with the current match state.'
    if (response.status === 422) message = message || 'This message was rejected by chat moderation.'
    if (response.status === 429) message = retryAfter ? `Please wait ${retryAfter}s before trying again.` : 'Too many requests. Please wait and try again.'
    throw new ApiError(message, response.status, retryAfter)
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}

const post = <T>(path: string, body: unknown, token?: string | null) =>
  request<T>(path, { method: 'POST', body: JSON.stringify(body) }, token)

export const api = {
  health: () => request<{ status: string }>('/api/health'),
  matches: () => request<MatchSummary[]>('/api/matches'),
  match: (id: string) => request<MatchSummary>(`/api/matches/${encodeURIComponent(id)}`),
  balls: (id: string, since: number, limit = 1000) =>
    request<BallPage>(`/api/matches/${encodeURIComponent(id)}/balls?since=${since}&limit=${limit}`),
  login: (email: string, password: string) => post<AuthResponse>('/api/auth/login', { email, password }),
  signup: (email: string, password: string, name: string) => post<AuthResponse>('/api/auth/signup', { email, password, name }),
  chatHistory: (id: string, before?: number | null) => request<ChatPage>(
    `/api/matches/${encodeURIComponent(id)}/chat?limit=50${before == null ? '' : `&before=${before}`}`),
  sendChat: (id: string, text: string, token: string) => post<ChatMessage>(`/api/matches/${encodeURIComponent(id)}/chat`, { text }, token),
  myPredictions: (id: string, token: string) => request<Prediction[]>(`/api/matches/${encodeURIComponent(id)}/predictions/me`, {}, token),
  predictionWindow: (id: string) => request<PredictionWindow>(`/api/matches/${encodeURIComponent(id)}/prediction-window`),
  predict: (id: string, token: string, choice: { cycle?: number; innings: number; over: number; bucket: PredictionBucket }) =>
    post<Prediction>(`/api/matches/${encodeURIComponent(id)}/predictions`, choice, token),
  leaderboard: (id: string, token: string) => request<Leaderboard>(`/api/matches/${encodeURIComponent(id)}/leaderboard?page=0&size=50`, {}, token),
  myLeaderboard: (id: string, token: string) => request<MyLeaderboard>(`/api/matches/${encodeURIComponent(id)}/leaderboard/me`, {}, token),
  commentary: (id: string, before?: number | null) => request<CommentaryPage>(
    `/api/matches/${encodeURIComponent(id)}/commentary?limit=40${before == null ? '' : `&before=${before}`}`),
  ask: (id: string, question: string, token: string) => post<AskResponse>(`/api/matches/${encodeURIComponent(id)}/ask`, { question }, token),
}

export function websocketBase(): string {
  const configured = import.meta.env.VITE_WS_BASE_URL as string | undefined
  if (configured) return configured.replace(/\/$/, '')
  if (base) return base.replace(/^http:/, 'ws:').replace(/^https:/, 'wss:')
  return `${location.protocol === 'https:' ? 'wss:' : 'ws:'}//${location.host}`
}
