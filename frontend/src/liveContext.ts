import { createContext, useContext, useEffect, useRef } from 'react'

export type Listener = (body: unknown) => void

export interface LiveContextValue {
  connected: boolean
  subscribe: (destination: string, listener: Listener) => () => void
}

export const LiveContext = createContext<LiveContextValue | null>(null)

/**
 * Calls onMessage for every message on a STOMP destination while the component is on screen.
 * "/user/queue/..." = your own private channel; "/topic/shops/{id}/queue" = a shop's public queue.
 */
export function useSubscription(destination: string | null, onMessage: (body: unknown) => void) {
  const live = useContext(LiveContext)
  const latest = useRef(onMessage)
  useEffect(() => {
    latest.current = onMessage
  })
  useEffect(() => {
    if (!live || !destination) return
    return live.subscribe(destination, (body) => latest.current(body))
  }, [live, destination])
}

/** True while the live connection is up (to show a small "live" / "reconnecting" badge). */
export function useLiveConnected(): boolean {
  return useContext(LiveContext)?.connected ?? false
}
