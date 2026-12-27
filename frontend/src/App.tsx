import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { api, ApiError } from './api/client'
import type { AuthResponse, MatchSummary } from './api/types'
import MatchWorkspace, { type Panel } from './features/MatchWorkspace'

type AuthMode = 'login' | 'signup'

export default function App() {
  const [health, setHealth] = useState<'checking' | 'online' | 'recovering'>('checking')
  const [matches, setMatches] = useState<MatchSummary[]>([])
  const [matchesError, setMatchesError] = useState('')
  const [matchId, setMatchId] = useState('demo')
  const [panel, setPanel] = useState<Panel>('live')
  const [session, setSession] = useState<AuthResponse | null>(null)
  const [authOpen, setAuthOpen] = useState(false)
  const [authMode, setAuthMode] = useState<AuthMode>('login')

  useEffect(() => {
    let active = true
    const checkHealth = () => api.health().then(() => { if (active) setHealth('online') }).catch(() => { if (active) setHealth('recovering') })
    void checkHealth()
    const healthTimer = window.setInterval(() => { if (document.visibilityState === 'visible') void checkHealth() }, 10_000)
    api.matches().then((items) => {
      if (!active) return
      setMatches(items)
      setMatchesError('')
      if (items.length && !items.some((item) => item.id === matchId)) setMatchId(items.some((item) => item.id === 'demo') ? 'demo' : items[0].id)
    }).catch((cause) => { if (active) setMatchesError(cause instanceof Error ? cause.message : 'Could not load matches.') })
    return () => { active = false; window.clearInterval(healthTimer) }
  }, [matchId])

  const expireSession = useCallback(() => setSession(null), [])
  const closeAuth = useCallback(() => setAuthOpen(false), [])
  const openAuth = (mode: AuthMode = 'login') => { setAuthMode(mode); setAuthOpen(true) }
  const onAuthenticated = (result: AuthResponse) => { setSession(result); setAuthOpen(false) }

  return <div className="app-shell">
    <header className="topbar"><a className="brand" href="#main"><span className="brand-mark" aria-hidden="true">K</span><span>KRIKBUZZ <b>LIVE</b></span></a>
      <nav className="main-nav" aria-label="Match navigation">{([
        ['live', 'Match centre'], ['predictions', 'Predictions'], ['leaderboard', 'Leaderboard'], ['chat', 'Fan chat'], ['ask', 'Ask'],
      ] as [Panel, string][]).map(([value, title]) => <button key={value} aria-current={panel === value ? 'page' : undefined} className={panel === value ? 'active' : ''} onClick={() => setPanel(value)}>{title}</button>)}</nav>
      <div className="account-area">{session ? <><span className="user-chip"><span className="user-avatar">{session.user.name.slice(0, 1).toUpperCase()}</span><span>{session.user.name}</span><small>{session.user.role}</small></span><button className="account-button" onClick={() => setSession(null)}>Sign out</button></> : <button className="account-button" onClick={() => openAuth()}>Sign in</button>}</div>
    </header>
    <main id="main" className="main-content">
      <div className="page-heading"><div><p className="eyebrow">YOUR CRICKET, LIVE</p><h1>Matchday, <span>in motion.</span></h1><p>Live deliveries, fan predictions and match-grounded answers.</p></div><div className="match-picker"><label htmlFor="match-select">MATCH</label><select id="match-select" value={matchId} onChange={(event) => setMatchId(event.target.value)} disabled={!matches.length}>{matches.length ? matches.map((match) => <option value={match.id} key={match.id}>{match.homeTeam} v {match.awayTeam} · {match.id}</option>) : <option value="demo">Demo match</option>}</select></div></div>
      <div className={`service-banner ${health}`} role="status"><span className="service-led" aria-hidden="true"/><span>{health === 'online' ? 'Match service connected' : health === 'checking' ? 'Connecting to match service…' : 'Match service is recovering · retrying automatically'}</span>{matchesError && health === 'online' && <span className="banner-detail">{matchesError}</span>}</div>
      {matches.length === 0 && health === 'online' ? <section className="empty-match panel"><p className="eyebrow">NO MATCHES FOUND</p><h2>The match list is empty.</h2><p>The demo simulator or a match needs to be available on the backend before a scoreboard can be shown.</p></section> : <MatchWorkspace key={matchId} matchId={matchId} session={session} panel={panel} onPanelChange={setPanel} onLogin={() => openAuth()} onSessionExpired={expireSession}/>}
    </main>
    <footer className="footer"><span>KRICKBUZZ LIVE</span><span>Scores come from the match service. Predictions use points only.</span><span>Built for the match.</span></footer>
    {authOpen && <AuthDialog mode={authMode} setMode={setAuthMode} onClose={closeAuth} onAuthenticated={onAuthenticated}/>}
  </div>
}

function AuthDialog({ mode, setMode, onClose, onAuthenticated }: { mode: AuthMode; setMode: (value: AuthMode) => void; onClose: () => void; onAuthenticated: (value: AuthResponse) => void }) {
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const dialogRef = useRef<HTMLElement>(null)
  useEffect(() => {
    const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null
    const dialog = dialogRef.current
    dialog?.querySelector<HTMLElement>('input,button')?.focus()
    const keydown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') { onClose(); return }
      if (event.key !== 'Tab' || !dialog) return
      const focusable = [...dialog.querySelectorAll<HTMLElement>('button:not(:disabled),input:not(:disabled)')]
      if (!focusable.length) return
      const first = focusable[0], last = focusable[focusable.length - 1]
      if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus() }
      else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus() }
    }
    document.addEventListener('keydown', keydown)
    return () => { document.removeEventListener('keydown', keydown); previous?.focus() }
  }, [onClose])
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setError(''); setBusy(true)
    try {
      const result = mode === 'login' ? await api.login(email, password) : await api.signup(email, password, name)
      onAuthenticated(result)
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : 'Could not complete sign in. Try again.')
    } finally { setBusy(false) }
  }
  return <div className="modal-scrim" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose() }}>
    <section ref={dialogRef} className="auth-dialog" role="dialog" aria-modal="true" aria-labelledby="auth-title"><button className="close-button" aria-label="Close sign in" onClick={onClose}>×</button><p className="eyebrow">YOUR MATCHDAY ACCOUNT</p><h2 id="auth-title">{mode === 'login' ? 'Welcome back.' : 'Join the conversation.'}</h2><p className="muted">Your short-lived access token stays in memory for this session.</p>
      <form onSubmit={(event) => void submit(event)}>{mode === 'signup' && <label>Name<input required autoComplete="name" maxLength={120} value={name} onChange={(event) => setName(event.target.value)}/></label>}<label>Email<input required type="email" autoComplete="email" maxLength={320} value={email} onChange={(event) => setEmail(event.target.value)}/></label><label>Password<input required type="password" autoComplete={mode === 'login' ? 'current-password' : 'new-password'} minLength={mode === 'signup' ? 12 : 1} maxLength={72} value={password} onChange={(event) => setPassword(event.target.value)}/>{mode === 'signup' && <small>Use at least 12 characters.</small>}</label>{error && <p className="inline-error" role="alert">{error}</p>}<button className="primary-button full-button" disabled={busy}>{busy ? 'Please wait…' : mode === 'login' ? 'Sign in' : 'Create FAN account'}</button></form>
      <p className="auth-switch">{mode === 'login' ? 'New to Krikbuzz?' : 'Already have an account?'} <button onClick={() => { setMode(mode === 'login' ? 'signup' : 'login'); setError('') }}>{mode === 'login' ? 'Create an account' : 'Sign in'}</button></p>
    </section>
  </div>
}
