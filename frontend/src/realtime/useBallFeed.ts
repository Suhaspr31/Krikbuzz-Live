import { useEffect, useRef, useState } from 'react'
import { api, websocketBase } from '../api/client'
import type { BallEvent } from '../api/types'
import { applyBallEvent, parseBallEvent, reconnectDelay } from './protocol.mjs'

export type SocketState = 'connecting' | 'live' | 'reconnecting' | 'syncing' | 'disconnected'
export interface BallSeed { balls: BallEvent[]; seq: number; cycle: number }
interface Feed { balls: BallEvent[]; seq: number; cycle: number }

export function useBallFeed(matchId: string, seed: BallSeed | null) {
  const [feed, setFeed] = useState<Feed>({ balls: [], seq: 0, cycle: 0 })
  const [status, setStatus] = useState<SocketState>('connecting')
  const feedRef = useRef(feed)
  const resyncRef = useRef<Promise<void> | null>(null)

  useEffect(() => {
    if (!seed) return
    const boot: Feed = { balls: seed.balls.slice(-100), seq: seed.seq, cycle: seed.cycle }
    feedRef.current = boot
    let disposed = false
    let socket: WebSocket | null = null
    let reconnectTimer: number | undefined
    let attempts = 0

    const commit = (next: Feed) => { feedRef.current = next; setFeed(next) }
    const append = (event: BallEvent) => {
      const result = applyBallEvent(feedRef.current, event)
      if (result.kind === 'applied') commit(result.feed)
      return result.kind
    }

    const resync = (target: number) => {
      if (resyncRef.current) return resyncRef.current
      setStatus('syncing')
      const task = (async () => {
        let cursor = feedRef.current.seq
        for (let pageNo = 0; pageNo < 10_000; pageNo++) {
          const page = await api.balls(matchId, cursor)
          if (!page.balls.length) break
        let advanced = false
          for (const ball of page.balls) {
            if (ball.seq <= cursor) continue
          if (ball.seq !== cursor + 1 || append(ball) !== 'applied') break
          cursor = ball.seq; advanced = true
          }
        if (!advanced || !page.hasMore || cursor >= target) break
        }
      })().finally(() => { resyncRef.current = null })
      resyncRef.current = task
      return task
    }

    const connect = () => {
      if (disposed) return
      setStatus(attempts === 0 ? 'connecting' : 'reconnecting')
      const url = `${websocketBase()}/ws?matchId=${encodeURIComponent(matchId)}&since=${feedRef.current.seq}`
      socket = new WebSocket(url)
      socket.onopen = () => { attempts = 0; setFeed(feedRef.current); setStatus('live') }
      socket.onmessage = (message) => {
        let raw: unknown
        try { raw = JSON.parse(message.data as string) } catch { setStatus('syncing'); void resync(feedRef.current.seq + 1); return }
        const event = parseBallEvent(raw)
        if (!event || event.matchId !== matchId) { setStatus('syncing'); return }
        const current = feedRef.current
        if (event.seq <= current.seq) return
        if (event.seq !== current.seq + 1 || event.cycle < current.cycle) {
          void resync(event.seq).then(() => {
            if (feedRef.current.seq >= event.seq) setStatus('live')
            else setStatus('syncing')
          }).catch(() => setStatus('disconnected'))
          return
        }
        append(event)
      }
      socket.onerror = () => { setStatus('reconnecting') }
      socket.onclose = () => {
        if (disposed) return
        setStatus('reconnecting')
        attempts += 1
        reconnectTimer = window.setTimeout(connect, reconnectDelay(attempts))
      }
    }

    connect()
    return () => { disposed = true; if (reconnectTimer) window.clearTimeout(reconnectTimer); socket?.close(1000, 'View closed') }
  }, [matchId, seed])

  return { ...feed, status }
}
