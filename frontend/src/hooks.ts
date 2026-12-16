import { useCallback, useEffect, useState } from 'react'
import { api, messageOf } from './api/client'
import type { MyBooking, QueueView, ShopSummary } from './api/types'
import { useSubscription } from './liveContext'

export interface Loaded<T> {
  data: T | null
  error: string | null
  reload: () => void
}

/** GET a JSON resource once (and again on reload). data stays null until the first answer. */
export function useApi<T>(path: string | null, token: string | null): Loaded<T> {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  const reload = useCallback(() => {
    if (!path) return
    api<T>(path, { token }).then((d) => { setData(d); setError(null) }).catch((e) => setError(messageOf(e)))
  }, [path, token])
  useEffect(reload, [reload])
  return { data, error, reload }
}

export function useShops(token: string | null): Loaded<ShopSummary[]> {
  return useApi<ShopSummary[]>('/shops', token)
}

export function useMyBookings(token: string | null, enabled: boolean): Loaded<MyBooking[]> {
  return useApi<MyBooking[]>(enabled ? '/bookings/me' : null, token)
}

/**
 * The live walk-in queue of one shop: loaded once over REST, then every change arrives as a full snapshot on
 * /topic/shops/{id}/queue, so this is always the latest complete truth. setQueue lets staff actions apply the
 * snapshot their own POST returns, without waiting for the push.
 */
export function useQueue(shopId: number, token: string) {
  const loaded = useApi<QueueView>(`/shops/${shopId}/queue`, token)
  const [pushed, setPushed] = useState<QueueView | null>(null)
  useSubscription(`/topic/shops/${shopId}/queue`, (body) => setPushed(body as QueueView))
  // Whichever snapshot is newer wins (computedAt is the server's clock).
  const queue = newest(loaded.data, pushed)
  return { queue, error: loaded.error, setQueue: setPushed }
}

function newest(a: QueueView | null, b: QueueView | null): QueueView | null {
  if (!a) return b
  if (!b) return a
  return new Date(b.computedAt) >= new Date(a.computedAt) ? b : a
}
