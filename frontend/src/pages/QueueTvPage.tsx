import { useEffect, useState } from 'react'
import { api } from '../api/client'
import type { ShopSummary } from '../api/types'
import { useAuth } from '../authContext'
import { useQueue } from '../hooks'
import { BrandMark, Icon } from '../icons'
import { LiveBadge } from '../ui'

/** Big-screen "now serving" board for a TV in the shop. Updates live; the button switches to full screen. */
export function QueueTvPage({ shopId }: { shopId: number }) {
  const { session } = useAuth()
  const token = session?.token ?? ''
  const [shop, setShop] = useState<ShopSummary | null>(null)
  const { queue } = useQueue(shopId, token)

  useEffect(() => {
    api<ShopSummary>(`/shops/${shopId}`, { token }).then(setShop).catch(() => setShop(null))
  }, [shopId, token])

  const serving = queue?.entries.filter((e) => e.status === 'IN_CHAIR') ?? []
  const waiting = queue?.entries.filter((e) => e.status === 'WAITING') ?? []

  function fullscreen() {
    if (document.fullscreenElement) document.exitFullscreen()
    else document.documentElement.requestFullscreen().catch(() => undefined)
  }

  return (
    <div className="tv">
      <div className="tv-head">
        <div className="row">
          <BrandMark />
          <div className="stack-sm">
            <span className="eyebrow">Walk-in queue</span>
            <h1>{shop?.name ?? '…'}</h1>
          </div>
        </div>
        <div className="row">
          <LiveBadge />
          <button className="ghost" onClick={fullscreen}><Icon name="expand" size={16} />Full screen</button>
          <a className="btn btn-quiet" href={`#/shops/${shopId}/queue`}><Icon name="x" size={16} />Close</a>
        </div>
      </div>
      <div className="tv-grid">
        <section className="card tv-panel">
          <h2>Now serving</h2>
          {serving.length === 0 && <p className="muted tv-idle">Chairs are free. Walk right in!</p>}
          <div className="tv-serving">
            {serving.map((e) => (
              <div key={e.entryId} className="row">
                <span className="big">#{e.ticket}</span>
                <div className="stack-sm">
                  <strong className="tv-name">{e.displayName}</strong>
                  <span className="muted">with {e.barberName}</span>
                </div>
              </div>
            ))}
          </div>
        </section>
        <section className="card tv-panel">
          <h2>Up next · {waiting.length}</h2>
          {waiting.length === 0 && <p className="muted tv-idle">No one waiting.</p>}
          <ol className="tv-next">
            {waiting.slice(0, 8).map((e) => (
              <li key={e.entryId}>
                <span className="tk">#{e.ticket}</span>
                <span>{e.displayName}</span>
                <span className="w">{e.estimatedWaitMinutes === null ? '—' : e.estimatedWaitMinutes === 0 ? 'Next' : `~${e.estimatedWaitMinutes} min`}</span>
              </li>
            ))}
          </ol>
          {waiting.length > 8 && <p className="muted section-tight">+ {waiting.length - 8} more</p>}
        </section>
      </div>
    </div>
  )
}
