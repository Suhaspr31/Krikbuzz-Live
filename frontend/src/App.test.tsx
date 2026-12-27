import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import axe from 'axe-core'
import App from './App'
import MatchWorkspace from './features/MatchWorkspace'
import { api, ApiError } from './api/client'
import type { AuthResponse, BallEvent, MatchSummary } from './api/types'

const summary: MatchSummary = {
  id: 'demo', status: 'LIVE', homeTeam: 'River Club', awayTeam: 'Harbour Club', cycle: 1, innings: 1,
  runs: 42, wickets: 1, overs: 1, balls: 0, runRate: 7, striker: 'A Player', nonStriker: 'B Player', latestSeq: 6,
}
const balls: BallEvent[] = Array.from({ length: 6 }, (_, index) => ({
  type: 'ball', seq: index + 1, matchId: 'demo', cycle: 1, innings: 1, over: 0, ball: index + 1,
  batterRuns: index === 5 ? 0 : 1, wideRuns: 0, noBallRuns: 0, byeRuns: 0, legByeRuns: 0,
  totalRuns: index === 5 ? 0 : 1, legal: true, wicket: index === 5, dismissal: index === 5 ? 'BOWLED' : null,
  inningsRuns: 42, wickets: 1, legalBalls: index + 1, createdAt: '2026-12-24T00:00:00Z',
}))
const session: AuthResponse = { token: 'test-token', user: { id: 'fan-1', email: 'fan@example.test', name: 'Fan One', role: 'FAN' } }
const sockets: TestSocket[] = []

class TestSocket {
  onopen: ((event: Event) => void) | null = null
  onmessage: ((event: MessageEvent) => void) | null = null
  onclose: ((event: CloseEvent) => void) | null = null
  onerror: ((event: Event) => void) | null = null
  readyState = 0
  constructor(readonly url: string) {
    sockets.push(this)
    queueMicrotask(() => { this.readyState = 1; this.onopen?.(new Event('open')) })
  }
  emit(value: unknown) { this.onmessage?.({ data: JSON.stringify(value) } as MessageEvent) }
  close() { this.readyState = 3; this.onclose?.({ code: 1000, reason: 'closed' } as CloseEvent) }
}

function setApiDefaults() {
  vi.spyOn(api, 'health').mockResolvedValue({ status: 'ok' })
  vi.spyOn(api, 'matches').mockResolvedValue([summary])
  vi.spyOn(api, 'match').mockResolvedValue(summary)
  vi.spyOn(api, 'balls').mockResolvedValue({ balls, nextSince: 6, hasMore: false })
  vi.spyOn(api, 'commentary').mockResolvedValue({ matchId: 'demo', limit: 40, nextCursor: null, commentary: [{
    deliveryId: 'delivery-6', seq: 6, cycle: 1, innings: 1, over: 0, ball: 6, status: 'READY',
    commentary: 'The over ends with a wicket.', source: 'FALLBACK', deliveryCreatedAt: '2026-12-24T00:00:00Z',
  }] })
  vi.spyOn(api, 'myPredictions').mockResolvedValue([])
  vi.spyOn(api, 'predictionWindow').mockResolvedValue({ matchId: 'demo', cycle: 1, innings: 1, over: 1,
    opensAt: new Date(Date.now() - 1000).toISOString(), closesAt: new Date(Date.now() + 17_000).toISOString(),
    open: true, secondsRemaining: 17, status: 'OPEN' })
  vi.spyOn(api, 'predict').mockResolvedValue({ id: 'prediction-1', matchId: 'demo', cycle: 1, innings: 1, over: 1, bucket: '6-10', createdAt: '2026-12-24T00:00:00Z', state: 'OPEN', points: null, actualBucket: null })
  vi.spyOn(api, 'leaderboard').mockResolvedValue({ matchId: 'demo', page: 0, size: 50, totalEntries: 1, entries: [{ rank: 1, userId: 'fan-1', name: 'Fan One', points: 10, predictionCount: 1, settledCount: 1, correctPredictions: 1, accuracyPercent: 100 }] })
  vi.spyOn(api, 'myLeaderboard').mockResolvedValue({ matchId: 'demo', userId: 'fan-1', rank: 1, points: 10, predictionCount: 1, settledCount: 1, correctPredictions: 1, accuracyPercent: 100 })
  vi.spyOn(api, 'chatHistory').mockResolvedValue({ matchId: 'demo', limit: 50, nextCursor: null, messages: [{ type: 'chat', id: 'chat-1', matchId: 'demo', chatSeq: 1, sender: 'Fan Two', text: 'Good over', createdAt: '2026-12-24T00:00:00Z' }] })
  vi.spyOn(api, 'sendChat').mockImplementation(async (_id, text) => ({ type: 'chat', id: 'chat-2', matchId: 'demo', chatSeq: 2, sender: 'Fan One', text, createdAt: '2026-12-24T00:00:01Z' }))
  vi.spyOn(api, 'ask').mockResolvedValue({ answer: 'River Club are 42 for 1 after 1.0 overs.', matchId: 'demo', snapshotSeq: 6, snapshotAt: '2026-12-24T00:00:02Z', source: 'DETERMINISTIC', limitations: [] })
  vi.spyOn(api, 'login').mockResolvedValue(session)
  vi.spyOn(api, 'signup').mockResolvedValue(session)
}

beforeEach(() => {
  sockets.length = 0
  setApiDefaults()
  vi.stubGlobal('WebSocket', TestSocket)
})
afterEach(() => vi.unstubAllGlobals())

describe('Krikbuzz Live React application', () => {
  it('shows recovery feedback and reloads match state after a transient backend failure', async () => {
    vi.mocked(api.match).mockRejectedValueOnce(new ApiError('starting', 503))
    render(<App />)
    expect(await screen.findByText(/service may be starting/i)).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('heading', { name: /River Club.*Harbour Club/ })).toBeInTheDocument(), { timeout: 3_000 })
    expect(api.match).toHaveBeenCalledTimes(2)
  })

  it('renders the real summary contract, cricket overs, ball history, connection and fallback commentary', async () => {
    render(<App />)
    expect(await screen.findByRole('heading', { name: /River Club.*Harbour Club/ })).toBeInTheDocument()
    expect(screen.getByLabelText('Current match score')).toHaveTextContent('42/1')
    expect(document.querySelector('.score-card .overs')).toHaveTextContent('1.0')
    expect(await screen.findByRole('list', { name: 'Recent ball by ball results' })).toHaveTextContent('Wicket')
    expect(screen.getAllByText('Live stream')).toHaveLength(2)
    expect(await screen.findByText('The over ends with a wicket.')).toBeInTheDocument()
    expect(screen.getByText('Fallback · cycle 1')).toBeInTheDocument()
  })

  it('keeps the header navigation synchronized with the match panels', async () => {
    const user = userEvent.setup()
    render(<App />)
    await screen.findByRole('heading', { name: /River Club.*Harbour Club/ })
    await user.click(within(screen.getByRole('navigation', { name: 'Match navigation' })).getByRole('button', { name: 'Predictions' }))
    expect(await screen.findByRole('heading', { name: 'Predict the over' })).toBeInTheDocument()
    expect(within(screen.getByRole('navigation', { name: 'Match navigation' })).getByRole('button', { name: 'Predictions' })).toHaveAttribute('aria-current', 'page')
  })

  it('applies a live delivery once and updates score and over notation', async () => {
    render(<App />)
    await screen.findByRole('heading', { name: /River Club.*Harbour Club/ })
    await waitFor(() => expect(sockets.length).toBeGreaterThan(0))
    sockets[0].emit({ ...balls[5], seq: 7, ball: 1, over: 1, batterRuns: 4, totalRuns: 4, inningsRuns: 46, wickets: 1, legalBalls: 7, wicket: false, dismissal: null })
    expect(await screen.findByLabelText('Current match score')).toHaveTextContent('46/1')
    expect(document.querySelector('.score-card .overs')).toHaveTextContent('1.1')
    expect(screen.getAllByText('FOUR').length).toBeGreaterThan(0)
  })

  it('opens login and signup, validates labels, and supports Escape to close', async () => {
    const user = userEvent.setup()
    render(<App />)
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getByRole('dialog', { name: 'Welcome back.' })).toBeInTheDocument()
    expect(screen.getByLabelText('Email')).toHaveAttribute('type', 'email')
    await user.click(screen.getByRole('button', { name: 'Create an account' }))
    expect(screen.getByRole('dialog', { name: 'Join the conversation.' })).toBeInTheDocument()
    expect(screen.getByLabelText('Name')).toHaveAttribute('autocomplete', 'name')
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('submits FAN predictions and renders the leaderboard contract', async () => {
    const user = userEvent.setup()
    render(<MatchWorkspace matchId="demo" session={session} onLogin={vi.fn()} onSessionExpired={vi.fn()} />)
    await screen.findByText('The over ends with a wicket.')
    await user.click(screen.getByRole('button', { name: 'Predictions' }))
    expect(await screen.findByText(/Prediction window open for Over 2/)).toBeInTheDocument()
    await user.click(screen.getByDisplayValue('6-10'))
    await user.click(screen.getByRole('button', { name: 'Submit prediction' }))
    await waitFor(() => expect(api.predict).toHaveBeenCalledWith('demo', 'test-token', { cycle: 1, innings: 1, over: 1, bucket: '6-10' }))
    expect(await screen.findByText('Prediction recorded by the match service.')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Leaderboard' }))
    expect(await screen.findByRole('table', { name: 'Match prediction leaderboard' })).toHaveTextContent('Fan One')
    expect(screen.getAllByText('10')).toHaveLength(2)
  })

  it('reloads prediction eligibility from the server after a reconnect or page refresh', async () => {
    const user = userEvent.setup()
    vi.mocked(api.predictionWindow)
      .mockResolvedValueOnce({ matchId: 'demo', cycle: 1, innings: 1, over: 1, opensAt: new Date().toISOString(),
        closesAt: new Date(Date.now() + 15_000).toISOString(), open: true, secondsRemaining: 15, status: 'OPEN' })
      .mockResolvedValueOnce({ matchId: 'demo', cycle: 1, innings: 1, over: 1, opensAt: new Date(Date.now() - 20_000).toISOString(),
        closesAt: new Date(Date.now() - 2_000).toISOString(), open: false, secondsRemaining: 0, status: 'WINDOW_EXPIRED' })
    const first = render(<MatchWorkspace matchId="demo" session={session} onLogin={vi.fn()} onSessionExpired={vi.fn()} />)
    await screen.findByText('The over ends with a wicket.')
    await user.click(screen.getByRole('button', { name: 'Predictions' }))
    expect(await screen.findByText(/Prediction window open for Over 2/)).toBeInTheDocument()
    first.unmount()

    render(<MatchWorkspace matchId="demo" session={session} onLogin={vi.fn()} onSessionExpired={vi.fn()} />)
    await screen.findByText('The over ends with a wicket.')
    await user.click(screen.getByRole('button', { name: 'Predictions' }))
    expect(await screen.findByText('The prediction window for this over has closed.')).toBeInTheDocument()
    expect(api.predictionWindow).toHaveBeenCalledTimes(2)
  })

  it('loads chat history, posts a message, and asks a deterministic match question', async () => {
    const user = userEvent.setup()
    render(<MatchWorkspace matchId="demo" session={session} onLogin={vi.fn()} onSessionExpired={vi.fn()} />)
    await screen.findByText('The over ends with a wicket.')
    await user.click(screen.getByRole('button', { name: 'Chat' }))
    expect(await screen.findByText('Good over')).toBeInTheDocument()
    await user.type(screen.getByLabelText('Write a chat message'), 'Well played')
    await user.click(screen.getByRole('button', { name: 'Send' }))
    expect(await screen.findByText('Well played')).toBeInTheDocument()
    expect(api.sendChat).toHaveBeenCalledWith('demo', 'Well played', 'test-token')
    await user.click(screen.getByRole('button', { name: 'Ask the Match' }))
    await user.click(screen.getByRole('button', { name: 'What is the current score?' }))
    await user.click(screen.getByRole('button', { name: 'Ask' }))
    expect(await screen.findByText('River Club are 42 for 1 after 1.0 overs.')).toBeInTheDocument()
    expect(api.ask).toHaveBeenCalledWith('demo', 'What is the current score?', 'test-token')
  })

  it('shows a resolved error state rather than leaving the match skeleton', async () => {
    vi.mocked(api.match).mockRejectedValueOnce(new Error('Match not found'))
    render(<MatchWorkspace matchId="demo" session={null} onLogin={vi.fn()} onSessionExpired={vi.fn()} />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Match not found')
    expect(screen.queryByLabelText('Loading match')).not.toBeInTheDocument()
  })

  it('keeps dialog keyboard focus behavior and the default workspace free of axe violations', async () => {
    const user = userEvent.setup()
    const { container } = render(<App />)
    await screen.findByRole('heading', { name: /River Club.*Harbour Club/ })
    const results = await axe.run(container, { rules: { 'color-contrast': { enabled: false } } })
    expect(results.violations).toEqual([])
    const opener = screen.getByRole('button', { name: 'Sign in' })
    await user.click(opener)
    const dialog = screen.getByRole('dialog')
    const close = within(dialog).getByRole('button', { name: 'Close sign in' })
    close.focus()
    await user.keyboard('{Tab}')
    expect(document.activeElement).toBe(within(dialog).getByLabelText('Email'))
    await user.keyboard('{Escape}')
    expect(document.activeElement).toBe(opener)
  })
})
