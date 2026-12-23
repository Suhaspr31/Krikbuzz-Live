import { useEffect, useRef, useState } from 'react'
import { api, websocketBase } from '../api/client'
import type { ChatMessage, ChatPage } from '../api/types'
import { mergeChatMessages, parseChatMessage, reconnectDelay } from './protocol.mjs'

export function useChatStream(matchId: string, initial: ChatPage | null) {
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [connection, setConnection] = useState<'connecting' | 'live' | 'reconnecting'>('connecting')
  const [oldestCursor, setOldestCursor] = useState<number | null>(null)
  const [loadingOlder, setLoadingOlder] = useState(false)
  const [historyError, setHistoryError] = useState('')
  const sequence = useRef(0)
  const messagesRef = useRef<ChatMessage[]>([])

  const add = (incoming: ChatMessage[]) => {
    const next = mergeChatMessages(messagesRef.current, incoming)
    messagesRef.current = next
    setMessages(next)
    sequence.current = Math.max(sequence.current, ...incoming.map((message) => message.chatSeq), 0)
  }

  useEffect(() => {
    if (!initial) return
    messagesRef.current = mergeChatMessages([], initial.messages)
    setMessages(messagesRef.current)
    sequence.current = initial.messages.reduce((max, row) => Math.max(max, row.chatSeq), 0)
    setOldestCursor(initial.nextCursor)
    let disposed = false
    let socket: WebSocket | null = null
    let timer: number | undefined
    let attempt = 0
    const connect = () => {
      if (disposed) return
      setConnection(attempt === 0 ? 'connecting' : 'reconnecting')
      socket = new WebSocket(`${websocketBase()}/ws/chat?matchId=${encodeURIComponent(matchId)}&since=${sequence.current}`)
      socket.onopen = () => { attempt = 0; setConnection('live') }
      socket.onmessage = (event) => {
        try {
          const message = parseChatMessage(JSON.parse(event.data as string) as unknown)
          if (message && message.matchId === matchId) add([message])
        } catch { /* Invalid frames are ignored; reconnect replay remains authoritative. */ }
      }
      socket.onclose = () => {
        if (disposed) return
        setConnection('reconnecting')
        void refreshGap()
        attempt += 1
        timer = window.setTimeout(connect, reconnectDelay(attempt))
      }
      socket.onerror = () => setConnection('reconnecting')
    }
    const refreshGap = async () => {
      const previous = sequence.current
      const recovered: ChatMessage[] = []
      let before: number | null = null
      try {
        for (let pageNo = 0; pageNo < 4; pageNo++) {
          const page = await api.chatHistory(matchId, before)
          recovered.push(...page.messages)
          if (page.messages.some((item) => item.chatSeq <= previous) || page.nextCursor === null) break
          before = page.nextCursor
        }
        add(recovered.filter((item) => item.chatSeq > previous))
      } catch { /* The next reconnect retries history recovery. */ }
    }
    connect()
    return () => { disposed = true; if (timer) window.clearTimeout(timer); socket?.close(1000, 'View closed') }
  }, [matchId, initial])

  const loadOlder = async () => {
    const before = messagesRef.current[0]?.chatSeq
    if (before == null || loadingOlder) return
    setLoadingOlder(true)
    setHistoryError('')
    try {
      const page = await api.chatHistory(matchId, before)
      add(page.messages)
      setOldestCursor(page.nextCursor)
    } catch (cause) {
      setHistoryError(cause instanceof Error ? cause.message : 'Could not load older messages.')
    } finally { setLoadingOlder(false) }
  }

  return { messages, connection, loadOlder, loadingOlder, historyError, canLoadOlder: oldestCursor !== null, add }
}
