import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { api, ApiError } from '../api/client'
import type { AskResponse, AuthResponse, BallEvent, ChatPage, MatchSummary, Prediction, PredictionBucket, PredictionWindow } from '../api/types'
import { useBallFeed, type BallSeed, type SocketState } from '../realtime/useBallFeed'
import { useChatStream } from '../realtime/useChatStream'
import { loadMatchBootstrap } from './match-bootstrap.mjs'

export type Panel = 'live' | 'predictions' | 'leaderboard' | 'chat' | 'ask'
interface Props { matchId: string; session: AuthResponse | null; panel?: Panel; onPanelChange?: (panel: Panel) => void; onLogin: () => void; onSessionExpired: () => void }
type Load<T> = { value: T | null; busy: boolean; error: string | null }

export default function MatchWorkspace({ matchId, session, panel: controlledPanel, onPanelChange, onLogin, onSessionExpired }: Props) {
  const [matchState, setMatchState] = useState<Load<MatchSummary>>({ value: null, busy: true, error: null })
  const [recovering, setRecovering] = useState(false)
  const [seed, setSeed] = useState<BallSeed | null>(null)
  const [localPanel, setLocalPanel] = useState<Panel>('live')
  const panel = controlledPanel ?? localPanel
  const selectPanel = (next: Panel) => { setLocalPanel(next); onPanelChange?.(next) }
  const [commentary, setCommentary] = useState<Load<Awaited<ReturnType<typeof api.commentary>>>>({ value: null, busy: true, error: null })
  const lastSummaryCycle = useRef('')
  const lastCommentarySeq = useRef(-1)

  useEffect(() => {
    let active = true
    let retryTimer: number | undefined
    let retryAttempt = 0
    const load = async () => {
      try {
        const { match, seed: initialSeed } = await loadMatchBootstrap(matchId, api)
        if (!active) return
        retryAttempt = 0
        setRecovering(false)
        setMatchState({ value: match, busy: false, error: null })
        setSeed(initialSeed)
        lastSummaryCycle.current = `${match.cycle}:${match.innings}`
      } catch (error) {
        if (!active) return
        setRecovering(isRetryable(error))
        setMatchState({ value: null, busy: false, error: message(error) })
        if (isRetryable(error)) {
          const delay = Math.min(1_000 * (2 ** retryAttempt), 15_000)
          retryAttempt += 1
          retryTimer = window.setTimeout(() => { void load() }, delay)
        }
      }
    }
    void load()
    return () => { active = false; if (retryTimer !== undefined) window.clearTimeout(retryTimer) }
  }, [matchId])

  const feed = useBallFeed(matchId, seed)
  const liveAnnouncement = useMemo(() => {
    const ball = feed.balls.at(-1)
    if (!ball || ball.seq !== feed.seq) return ''
    if (ball.wicket) return `Wicket in over ${ball.over + 1}. The score is ${ball.inningsRuns} for ${ball.wickets}.`
    if (ball.legal && ball.legalBalls > 0 && ball.legalBalls % 6 === 0) return `Over ${Math.floor(ball.legalBalls / 6)} complete. ${ball.inningsRuns} for ${ball.wickets}.`
    return ''
  }, [feed.seq, feed.balls])
  const liveMatch = useMemo(() => {
    const last = feed.balls.at(-1)
    const base = matchState.value
    if (!base || !last || last.seq !== feed.seq) return base
    return { ...base, cycle: last.cycle, innings: last.innings, runs: last.inningsRuns, wickets: last.wickets,
      overs: Math.floor(last.legalBalls / 6), balls: last.legalBalls % 6, runRate: last.legalBalls === 0 ? 0 : Number((last.inningsRuns * 6 / last.legalBalls).toFixed(2)) }
  }, [feed.balls, feed.seq, matchState.value])

  useEffect(() => {
    if (!feed.balls.length || !matchState.value) return
    const latest = feed.balls.at(-1)!
    const marker = `${latest.cycle}:${latest.innings}`
    if (marker === lastSummaryCycle.current) return
    lastSummaryCycle.current = marker
    void api.match(matchId).then((value) => setMatchState({ value, busy: false, error: null })).catch(() => undefined)
  }, [feed.seq, feed.balls, matchId, matchState.value])

  useEffect(() => {
    if (!seed || (lastCommentarySeq.current >= 0 && feed.seq - lastCommentarySeq.current < 4)) return
    lastCommentarySeq.current = feed.seq
    let active = true
    const load = async () => {
      try { const value = await api.commentary(matchId); if (active) setCommentary({ value, busy: false, error: null }) }
      catch (error) { if (active) setCommentary({ value: null, busy: false, error: message(error) }) }
    }
    setCommentary((current) => ({ ...current, busy: current.value === null, error: null }))
    void load()
    return () => { active = false }
  }, [matchId, feed.seq, seed])

  if (matchState.busy) return <section className="workspace-skeleton" aria-label="Loading match"><div className="skeleton wide"/><div className="skeleton score"/><div className="skeleton wide"/></section>
  if (!matchState.value) return <section className="panel error-panel" role="alert"><h2>{recovering ? 'Reconnecting to the match service' : 'Match unavailable'}</h2><p>{matchState.error}</p><p>{recovering ? 'The service may be starting. This page will retry automatically.' : 'Confirm the backend is running and the match ID exists.'}</p></section>
  const match = liveMatch ?? matchState.value
  const lastBalls = feed.balls.filter((ball) => ball.cycle === match.cycle && ball.innings === match.innings).slice(-8)
  return <div className="workspace">
    <section className="score-card" aria-label="Current match score"><p className="sr-only" aria-live="polite" aria-atomic="true">{liveAnnouncement}</p>
      <div className="score-head"><div><p className="eyebrow">MATCH CENTRE <span>·</span> CYCLE {match.cycle} · INNINGS {match.innings}</p><h1>{match.homeTeam}<span className="versus"> v </span>{match.awayTeam}</h1></div><LiveBadge status={match.status} socket={feed.status}/></div>
      <div className="score-content"><div className="score-main"><div className="score-number" aria-label={`${match.runs} runs for ${match.wickets} wickets`}>{match.runs}<span>/{match.wickets}</span></div><div className="overs">{match.overs}.{match.balls} <span>overs</span></div></div>
        <div className="score-meta"><Metric label="Batting" value={lastBalls.length ? (match.innings === 1 ? match.homeTeam : match.awayTeam) : (match.innings === 1 ? match.homeTeam : match.awayTeam)}/><Metric label="Run rate" value={match.runRate.toFixed(2)}/><Metric label="Striker" value={match.striker || 'Not tracked'}/><Metric label="Non-striker" value={match.nonStriker || 'Not tracked'}/></div></div>
      <div className="score-foot"><span className="status-text">{match.status}</span><span>{feed.status === 'live' ? 'Ball stream connected' : socketLabel(feed.status)}</span><span className="seq">SEQ {feed.seq}</span></div>
    </section>

    <nav className="section-tabs" aria-label="Match sections">
      {(['live', 'predictions', 'leaderboard', 'chat', 'ask'] as Panel[]).map((item) => <button key={item} aria-current={panel === item ? 'page' : undefined} className={panel === item ? 'selected' : ''} onClick={() => selectPanel(item)}>{item === 'ask' ? 'Ask the Match' : item === 'live' ? 'Ball by ball' : item[0].toUpperCase() + item.slice(1)}</button>)}
    </nav>

    {panel === 'live' && <div className="content-grid"><section className="panel"><div className="panel-title"><div><p className="eyebrow">LIVE FEED</p><h2>Recent deliveries</h2></div><span className={`connection ${feed.status}`}>{socketLabel(feed.status)}</span></div>
      {lastBalls.length === 0 ? <Empty title="Waiting for the first delivery" detail="The scoreboard is connected to the match service."/> : <ol className="ball-list" aria-label="Recent ball by ball results">{lastBalls.slice().reverse().map((ball) => <BallRow key={`${ball.matchId}-${ball.seq}`} ball={ball}/>)}</ol>}
      <p className="small-note">Live sequence is authoritative. Recent feed is limited to the latest 100 events in memory.</p>
    </section><CommentaryPanel state={commentary}/></div>}
    {panel === 'predictions' && <PredictionPanel match={match} latestBalls={lastBalls} token={session?.token ?? null} role={session?.user.role ?? null} onLogin={onLogin} onSessionExpired={onSessionExpired}/>}
    {panel === 'leaderboard' && <LeaderboardPanel matchId={matchId} token={session?.token ?? null} role={session?.user.role ?? null} onLogin={onLogin} onSessionExpired={onSessionExpired}/>}
    {panel === 'chat' && <ChatPanel matchId={matchId} token={session?.token ?? null} role={session?.user.role ?? null} onLogin={onLogin} onSessionExpired={onSessionExpired}/>}
    {panel === 'ask' && <AskPanel matchId={matchId} token={session?.token ?? null} role={session?.user.role ?? null} onLogin={onLogin} onSessionExpired={onSessionExpired}/>}
  </div>
}

function LiveBadge({ status, socket }: { status: string; socket: SocketState }) {
  const live = status === 'LIVE'
  return <div className={`live-badge ${live ? 'is-live' : ''}`}><span aria-hidden="true" className="live-dot"/><span>{live ? 'LIVE' : status}</span><span className="badge-divider"/><span className="badge-connection">{socketLabel(socket)}</span></div>
}
function socketLabel(status: SocketState) { return ({ connecting: 'Connecting', live: 'Live stream', reconnecting: 'Reconnecting', syncing: 'Syncing history', disconnected: 'Disconnected' })[status] }
function Metric({ label, value }: { label: string; value: string | number }) { return <div className="metric"><span>{label}</span><strong>{value}</strong></div> }
function Empty({ title, detail }: { title: string; detail: string }) { return <div className="empty-state"><strong>{title}</strong><p>{detail}</p></div> }
function BallRow({ ball }: { ball: BallEvent }) {
  const extras = ball.wideRuns + ball.noBallRuns + ball.byeRuns + ball.legByeRuns
  const label = ball.wicket ? `Wicket${ball.dismissal ? ` · ${ball.dismissal.toLowerCase()}` : ''}` : ball.batterRuns === 4 ? 'FOUR' : ball.batterRuns === 6 ? 'SIX' : ball.totalRuns === 0 ? 'Dot ball' : `${ball.totalRuns} run${ball.totalRuns === 1 ? '' : 's'}`
  return <li className={`ball-row ${ball.wicket ? 'wicket' : ball.batterRuns === 4 || ball.batterRuns === 6 ? 'boundary' : ''}`}><span className="ball-over">{ball.over + 1}.{ball.ball}</span><span className="ball-result">{label}{extras > 0 && !ball.wicket && <small> · extras {extras}</small>}</span><strong>{ball.inningsRuns}/{ball.wickets}</strong></li>
}
function CommentaryPanel({ state }: { state: Load<Awaited<ReturnType<typeof api.commentary>>> }) {
  return <section className="panel"><div className="panel-title"><div><p className="eyebrow">AI COMMENTARY</p><h2>From the match</h2></div><span className="pill">Grounded</span></div>
    {state.busy && !state.value ? <div className="skeleton-stack"><div className="skeleton line"/><div className="skeleton line"/></div> : state.error && !state.value ? <p className="inline-error" role="alert">{state.error}</p> : !state.value?.commentary.length ? <Empty title="No commentary yet" detail="Commentary appears after a delivery is committed."/> : <ul className="commentary-list">{state.value.commentary.slice(0, 8).map((item) => <li key={item.deliveryId}><span className="commentary-ball">{item.over + 1}.{item.ball}</span><div><p>{item.status === 'PENDING' ? 'Commentary is being prepared…' : item.commentary}</p><small>{item.source === 'AI' ? 'AI' : item.source === 'FALLBACK' ? 'Fallback' : 'Queued'} · cycle {item.cycle}</small></div></li>)}</ul>}
  </section>
}

function PredictionPanel({ match, latestBalls, token, role, onLogin, onSessionExpired }: { match: MatchSummary; latestBalls: BallEvent[]; token: string | null; role: string | null; onLogin: () => void; onSessionExpired: () => void }) {
  const [rowState, setRowState] = useState<{ key: string; rows: Prediction[] } | null>(null)
  const [windowState, setWindowState] = useState<PredictionWindow | null>(null)
  const [windowError, setWindowError] = useState(false)
  const [now, setNow] = useState<number | null>(null)
  const [loadedKey, setLoadedKey] = useState('')
  const [sending, setSending] = useState(false)
  const [choice, setChoice] = useState<PredictionBucket | null>(null)
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const key = token && role === 'FAN' ? `${match.id}:${token}` : ''
  const rows = rowState?.key === key ? rowState.rows : []
  const loading = Boolean(key && loadedKey !== key)
  useEffect(() => {
    let active = true
    const load = async () => {
      try { const value = await api.predictionWindow(match.id); if (active) { setWindowState(value); setWindowError(false) } }
      catch { if (active) setWindowError(true) }
    }
    void load()
    const timer = window.setInterval(() => { if (document.visibilityState === 'visible') void load() }, 3000)
    return () => { active = false; window.clearInterval(timer) }
  }, [match.id])
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [])
  useEffect(() => {
    if (!token || role !== 'FAN') return
    let active = true
    const requestKey = `${match.id}:${token}`
    api.myPredictions(match.id, token).then((data) => { if (active) setRowState({ key: requestKey, rows: data }) }).catch((cause) => { if (cause instanceof ApiError && cause.status === 401) onSessionExpired(); else if (active) setError(message(cause)) }).finally(() => { if (active) setLoadedKey(requestKey) })
    return () => { active = false }
  }, [match.id, token, role, onSessionExpired])
  const current = rows.find((row) => row.cycle === match.cycle && row.innings === match.innings && row.over === match.overs)
  const started = latestBalls.some((ball) => ball.over === match.overs)
  const windowMatches = windowState?.cycle === match.cycle && windowState.innings === match.innings && windowState.over === match.overs
  const secondsRemaining = windowState?.closesAt
    ? now === null ? windowState.secondsRemaining : Math.max(0, Math.ceil((Date.parse(windowState.closesAt) - now) / 1000))
    : 0
  const canVote = role === 'FAN' && !current && !started && match.innings > 0 && match.status !== 'COMPLETE'
    && windowState?.open === true && windowMatches && secondsRemaining > 0
  const submit = async () => {
    if (!token || !choice || sending || !canVote) return
    setSending(true); setError(''); setNotice('')
    try {
      const created = await api.predict(match.id, token, { cycle: match.cycle, innings: match.innings, over: match.overs, bucket: choice })
      setRowState({ key, rows: [created, ...rows] }); setNotice('Prediction recorded by the match service.')
    } catch (cause) { if (cause instanceof ApiError && cause.status === 401) onSessionExpired(); else setError(message(cause)) }
    finally { setSending(false) }
  }
  return <section className="panel feature-panel"><div className="panel-title"><div><p className="eyebrow">KL-007</p><h2>Predict the over</h2></div><span className="pill">No stakes · points only</span></div>
    <p className="lead-copy">Choose the total team runs for over {match.overs + 1}. The server opens an 18-second window before the next over and closes it at the deadline or when that over's first delivery is committed.</p>
    <p className="prediction-window" role="status" aria-live="polite">{canVote ? `Prediction window open for Over ${match.overs + 1} · closes in ${secondsRemaining}s.` : windowError ? 'Prediction status is temporarily unavailable.' : windowState?.status === 'OVER_IN_PROGRESS' ? 'The current over is underway. The next window opens after it finishes.' : windowState?.status === 'WINDOW_EXPIRED' ? 'The prediction window for this over has closed.' : windowState?.status === 'OVER_ALREADY_STARTED' ? 'This over has started; predictions are closed.' : 'Checking the next prediction window…'}</p>
    {!token ? <Gate onLogin={onLogin} text="Sign in as a fan to submit a prediction."/> : role !== 'FAN' ? <p className="muted">Prediction submissions are available to FAN accounts.</p> : null}
    {loading ? <div className="skeleton line"/> : current ? <div className="prediction-result"><span className="prediction-state">{current.state}</span><strong>Over {current.over + 1}: {current.bucket}</strong><span>{current.state === 'SETTLED' ? `${current.points ?? 0} points · actual ${current.actualBucket ?? 'unavailable'}` : current.state === 'VOID' ? 'This over did not start.' : 'Awaiting settlement'}</span></div> : canVote ? <><fieldset className="choice-row"><legend className="sr-only">Choose a runs bucket</legend>{(['0-5', '6-10', '11+'] as PredictionBucket[]).map((bucket) => <label className={`choice ${choice === bucket ? 'active' : ''}`} key={bucket}><input type="radio" name="prediction-bucket" value={bucket} checked={choice === bucket} onChange={() => setChoice(bucket)}/><strong>{bucket}</strong><span>runs</span></label>)}</fieldset><button className="primary-button" disabled={!choice || sending} onClick={() => void submit()}>{sending ? 'Submitting…' : 'Submit prediction'}</button></> : <Empty title={started ? 'This over is closed' : 'No prediction open'} detail={started ? 'The first delivery has already been recorded.' : 'The match has no open over to predict right now.'}/>}
    {notice && <p className="success-note" role="status">{notice}</p>}{error && <p className="inline-error" role="alert">{error}</p>}
  </section>
}

function LeaderboardPanel({ matchId, token, role, onLogin, onSessionExpired }: { matchId: string; token: string | null; role: string | null; onLogin: () => void; onSessionExpired: () => void }) {
  const [resultState, setResultState] = useState<{ key: string; data: Awaited<ReturnType<typeof api.leaderboard>>; mine: Awaited<ReturnType<typeof api.myLeaderboard>> } | null>(null)
  const [error, setError] = useState('')
  const key = token && role ? `${matchId}:${token}` : ''
  const data = resultState?.key === key ? resultState.data : null
  const mine = resultState?.key === key ? resultState.mine : null
  useEffect(() => {
    if (!token || !role) return
    let active = true
    const load = async () => {
      try { const [board, self] = await Promise.all([api.leaderboard(matchId, token), api.myLeaderboard(matchId, token)]); if (active) { setResultState({ key: `${matchId}:${token}`, data: board, mine: self }); setError('') } }
      catch (cause) { if (cause instanceof ApiError && cause.status === 401) onSessionExpired(); else if (active) setError(message(cause)) }
    }
    void load()
    const timer = window.setInterval(() => { if (document.visibilityState === 'visible') void load() }, 30_000)
    return () => { active = false; window.clearInterval(timer) }
  }, [matchId, token, role, onSessionExpired])
  if (!token) return <section className="panel feature-panel"><PanelHeading eyebrow="KL-007" title="Leaderboard"/><Gate onLogin={onLogin} text="Sign in to view the leaderboard."/></section>
  return <section className="panel feature-panel"><PanelHeading eyebrow="KL-007" title="Leaderboard"/>{mine && <div className="your-standing"><div><span>Your points</span><strong>{mine.points}</strong></div><div><span>Rank</span><strong>{mine.rank ?? '—'}</strong></div><div><span>Exact picks</span><strong>{mine.correctPredictions}/{mine.settledCount}</strong></div></div>}
    {error ? <p className="inline-error" role="alert">{error}</p> : !data ? <div className="skeleton-stack"><div className="skeleton line"/><div className="skeleton line"/></div> : data.entries.length === 0 ? <Empty title="No settled predictions yet" detail="The leaderboard will show points after an over is settled."/> : <div className="table-wrap"><table><caption className="sr-only">Match prediction leaderboard</caption><thead><tr><th scope="col">Rank</th><th scope="col">Fan</th><th scope="col">Points</th><th scope="col">Exact</th></tr></thead><tbody>{data.entries.map((row) => <tr key={row.userId} className={row.userId === mine?.userId ? 'self-row' : ''}><td>#{row.rank}</td><td>{row.name}</td><td><strong>{row.points}</strong></td><td>{row.correctPredictions}/{row.settledCount}</td></tr>)}</tbody></table></div>}
  </section>
}

function ChatPanel({ matchId, token, role, onLogin, onSessionExpired }: { matchId: string; token: string | null; role: string | null; onLogin: () => void; onSessionExpired: () => void }) {
  const [initial, setInitial] = useState<ChatPage | null>(null)
  const [loadError, setLoadError] = useState('')
  const [text, setText] = useState('')
  const [sending, setSending] = useState(false)
  const [error, setError] = useState('')
  const bottom = useRef<HTMLDivElement>(null)
  const list = useRef<HTMLOListElement>(null)
  const pinnedToBottom = useRef(true)
  useEffect(() => {
    let active = true
    api.chatHistory(matchId).then((page) => { if (active) setInitial(page) }).catch((cause) => { if (active) setLoadError(message(cause)) })
    return () => { active = false }
  }, [matchId])
  const stream = useChatStream(matchId, initial)
  useEffect(() => { if (pinnedToBottom.current) bottom.current?.scrollIntoView({ behavior: 'smooth', block: 'end' }) }, [stream.messages.length])
  const canSend = role === 'FAN' || role === 'ADMIN'
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (!token || !canSend || !text.trim() || sending) return
    setSending(true); setError('')
    try { const saved = await api.sendChat(matchId, text, token); stream.add([saved]); setText('') }
    catch (cause) { if (cause instanceof ApiError && cause.status === 401) onSessionExpired(); else setError(message(cause)) }
    finally { setSending(false) }
  }
  return <section className="panel chat-panel"><div className="panel-title"><div><p className="eyebrow">FAN CHAT</p><h2>Match conversation</h2></div><span className={`connection ${stream.connection}`}>{stream.connection === 'live' ? 'Live' : stream.connection}</span></div>
    {stream.canLoadOlder && <button className="quiet-button older-button" disabled={stream.loadingOlder} onClick={() => void stream.loadOlder()}>{stream.loadingOlder ? 'Loading…' : 'Load older messages'}</button>}
    {stream.historyError && <p className="inline-error" role="alert">{stream.historyError}</p>}
    {loadError && <p className="inline-error" role="alert">{loadError}</p>}
    <ol ref={list} onScroll={(event) => { const node = event.currentTarget; pinnedToBottom.current = node.scrollHeight - node.scrollTop - node.clientHeight < 45 }} className="chat-list" aria-label="Fan chat messages">{stream.messages.length === 0 && !loadError ? <li><Empty title="Start the conversation" detail="Be kind. Messages are moderated by the server."/></li> : stream.messages.map((item) => <li className="chat-message" key={item.chatSeq}><div className="chat-avatar" aria-hidden="true">{item.sender.trim().slice(0, 1).toUpperCase() || 'F'}</div><div className="chat-body"><div><strong>{item.sender}</strong><time dateTime={item.createdAt}>{timeAgo(item.createdAt)}</time></div><p>{item.text}</p></div></li>)}</ol><div ref={bottom}/>
    {!token ? <Gate onLogin={onLogin} text="Sign in to join the chat."/> : !canSend ? <p className="muted">Posting is limited to FAN and ADMIN accounts.</p> : <form className="chat-composer" onSubmit={(event) => void submit(event)}><label className="sr-only" htmlFor="chat-text">Write a chat message</label><textarea id="chat-text" maxLength={500} rows={2} value={text} onChange={(event) => setText(event.target.value)} placeholder="Share a thought about the match"/><div className="composer-foot"><span>{text.length}/500</span><button className="primary-button" disabled={sending || !text.trim()}>{sending ? 'Sending…' : 'Send'}</button></div></form>}
    {error && <p className="inline-error" role="alert">{error}</p>}
  </section>
}

function AskPanel({ matchId, token, role, onLogin, onSessionExpired }: { matchId: string; token: string | null; role: string | null; onLogin: () => void; onSessionExpired: () => void }) {
  const [question, setQuestion] = useState('')
  const [answer, setAnswer] = useState<AskResponse | null>(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const suggestions = ['What is the current score?', 'What happened in the last over?', 'How many wickets have fallen?', 'What is the current run rate?']
  const submit = async (event?: FormEvent) => {
    event?.preventDefault()
    if (!token || !question.trim() || busy) return
    setBusy(true); setError(''); setAnswer(null)
    try { setAnswer(await api.ask(matchId, question.trim(), token)) }
    catch (cause) { if (cause instanceof ApiError && cause.status === 401) onSessionExpired(); else setError(message(cause)) }
    finally { setBusy(false) }
  }
  return <section className="panel ask-panel"><div className="ask-intro"><p className="eyebrow">GROUNDED IN THE MATCH</p><h2>Ask the Match</h2><p>Answers use saved match facts. Unsupported information is called out instead of guessed.</p></div>
    {!token ? <Gate onLogin={onLogin} text="Sign in to ask a question about this match."/> : role !== 'FAN' && role !== 'ADMIN' ? <p className="muted">Ask the Match is available to FAN and ADMIN accounts.</p> : <form onSubmit={(event) => void submit(event)}><label htmlFor="ask-question">Your question</label><textarea id="ask-question" maxLength={300} rows={3} value={question} onChange={(event) => setQuestion(event.target.value)} placeholder="Ask about the score, last over, wickets or run rate"/><div className="composer-foot"><span>{question.length}/300</span><button className="primary-button" disabled={busy || !question.trim()}>{busy ? 'Checking match facts…' : 'Ask'}</button></div>
      <div className="suggestions" aria-label="Question suggestions">{suggestions.map((suggestion) => <button type="button" key={suggestion} onClick={() => setQuestion(suggestion)}>{suggestion}</button>)}</div></form>}
    {error && <p className="inline-error" role="alert">{error}</p>}
    {answer && <article className="answer-card" aria-live="polite"><div className="answer-meta"><span>{answer.source}</span><span>Snapshot seq {answer.snapshotSeq}</span><time dateTime={answer.snapshotAt}>{new Date(answer.snapshotAt).toLocaleTimeString()}</time></div><p>{answer.answer}</p>{answer.limitations.length > 0 && <ul>{answer.limitations.map((item) => <li key={item}>{item}</li>)}</ul>}</article>}
  </section>
}

function Gate({ onLogin, text }: { onLogin: () => void; text: string }) { return <div className="gate"><p>{text}</p><button className="secondary-button" onClick={onLogin}>Sign in</button></div> }
function PanelHeading({ eyebrow, title }: { eyebrow: string; title: string }) { return <div className="panel-title"><div><p className="eyebrow">{eyebrow}</p><h2>{title}</h2></div></div> }
function message(error: unknown) { return error instanceof Error ? error.message : 'Something went wrong. Try again.' }
function isRetryable(error: unknown) { return error instanceof ApiError && (error.status === 0 || error.status >= 500) }
function timeAgo(timestamp: string) { const seconds = Math.max(0, Math.floor((Date.now() - new Date(timestamp).getTime()) / 1000)); return seconds < 60 ? `${seconds}s ago` : seconds < 3600 ? `${Math.floor(seconds / 60)}m ago` : new Date(timestamp).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) }
