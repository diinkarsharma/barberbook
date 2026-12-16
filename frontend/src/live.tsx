import { Client, type IMessage, type StompSubscription } from '@stomp/stompjs'
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { useAuth } from './authContext'
import { LiveContext, type Listener, type LiveContextValue } from './liveContext'

// One STOMP connection per logged-in tab, shared by every page.
// - The JWT goes in the CONNECT frame (browsers can't add headers to the WebSocket handshake).
// - stompjs reconnects by itself; we re-subscribe every active destination after each (re)connect.
// - Pushes are a courtesy: pages still load their data over REST and treat a push as "something changed".

function brokerUrl(): string {
  const scheme = window.location.protocol === 'https:' ? 'wss' : 'ws'
  return `${scheme}://${window.location.host}/ws`
}

export function LiveProvider({ children }: { children: ReactNode }) {
  const { session } = useAuth()
  const [connected, setConnected] = useState(false)
  const clientRef = useRef<Client | null>(null)
  const listeners = useRef(new Map<string, Set<Listener>>())          // destination -> page callbacks
  const stompSubs = useRef(new Map<string, StompSubscription>())      // destination -> STOMP subscription

  const deliver = useCallback((message: IMessage) => {
    const body: unknown = JSON.parse(message.body)
    listeners.current.get(message.headers.destination)?.forEach((listener) => listener(body))
  }, [])

  const subscribeOnServer = useCallback((destination: string) => {
    const client = clientRef.current
    if (client?.connected && !stompSubs.current.has(destination)) {
      stompSubs.current.set(destination, client.subscribe(destination, deliver))
    }
  }, [deliver])

  useEffect(() => {
    if (!session) return
    const subs = stompSubs.current          // same Map object for the whole effect, including its cleanup
    const client = new Client({
      brokerURL: brokerUrl(),
      connectHeaders: { Authorization: `Bearer ${session.token}` },
      reconnectDelay: 5000,
      onConnect: () => {
        setConnected(true)
        subs.clear()
        for (const destination of listeners.current.keys()) subscribeOnServer(destination)
      },
      onWebSocketClose: () => setConnected(false),
      onStompError: (frame) => console.warn('Live connection refused:', frame.headers.message),
    })
    clientRef.current = client
    client.activate()
    return () => {
      clientRef.current = null
      subs.clear()
      setConnected(false)
      client.deactivate()
    }
  }, [session, subscribeOnServer])

  const value = useMemo<LiveContextValue>(() => ({
    connected,
    subscribe: (destination, listener) => {
      let set = listeners.current.get(destination)
      if (!set) {
        set = new Set()
        listeners.current.set(destination, set)
      }
      set.add(listener)
      subscribeOnServer(destination)
      return () => {
        set.delete(listener)
        if (set.size === 0) {
          listeners.current.delete(destination)
          stompSubs.current.get(destination)?.unsubscribe()
          stompSubs.current.delete(destination)
        }
      }
    },
  }), [connected, subscribeOnServer])

  return <LiveContext.Provider value={value}>{children}</LiveContext.Provider>
}
