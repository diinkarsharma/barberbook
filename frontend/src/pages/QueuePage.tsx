import { useEffect, useState } from 'react'
import { api, messageOf } from '../api/client'
import type { JoinQueueResponse, Service, ShopSummary } from '../api/types'
import { useAuth } from '../authContext'
import { duration, priceText } from '../format'
import { useQueue } from '../hooks'
import { Icon } from '../icons'
import { useToast } from '../toastContext'
import { BackLink, Banner } from '../ui'
import { QueueBoard } from './QueueBoard'

/** Public live queue of one shop. Customers can join; their own entry is highlighted. */
export function QueuePage({ shopId }: { shopId: number }) {
  const { session } = useAuth()
  const token = session?.token ?? ''
  const toast = useToast()
  const storageKey = `barberbook.queue.${shopId}`
  const [shop, setShop] = useState<ShopSummary | null>(null)
  const [services, setServices] = useState<Service[]>([])
  const [serviceId, setServiceId] = useState<number | null>(null)
  const [myEntryId, setMyEntryId] = useState<number | null>(() => Number(sessionStorage.getItem(storageKey)) || null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const { queue, setQueue } = useQueue(shopId, token)

  useEffect(() => {
    Promise.all([api<ShopSummary>(`/shops/${shopId}`, { token }), api<Service[]>(`/shops/${shopId}/services`, { token })])
      .then(([s, sv]) => {
        setShop(s)
        setServices(sv)
        setServiceId((sv.find((x) => x.name === 'Haircut') ?? sv[0])?.id ?? null)
      })
      .catch((e) => setError(messageOf(e)))
  }, [shopId, token])

  async function join() {
    setBusy(true)
    try {
      const joined = await api<JoinQueueResponse>(`/shops/${shopId}/queue`, { method: 'POST', token, body: { serviceId } })
      sessionStorage.setItem(storageKey, String(joined.entryId))
      setMyEntryId(joined.entryId)
      setQueue(joined.queue)
      toast(`You're in! Your ticket is #${joined.ticket}.`, 'success')
    } catch (e) {
      toast(messageOf(e), 'error')
    } finally {
      setBusy(false)
    }
  }

  const waiting = queue?.entries.filter((e) => e.status === 'WAITING') ?? []
  const serving = queue?.entries.filter((e) => e.status === 'IN_CHAIR') ?? []
  const mine = queue?.entries.find((e) => e.entryId === myEntryId && (e.status === 'WAITING' || e.status === 'IN_CHAIR'))
  const myPosition = mine ? waiting.findIndex((e) => e.entryId === mine.entryId) + 1 : 0
  const isCustomer = session?.user.role === 'CUSTOMER'

  return (
    <main className="page fade-in">
      <BackLink href={`#/shops/${shopId}`}>{shop?.name ?? 'Shop'}</BackLink>
      <div className="section-head">
        <div className="stack-sm">
          <span className="eyebrow">Walk-ins · live</span>
          <h1>{shop?.name ?? 'Walk-in queue'}</h1>
          {shop?.area && <span className="muted"><Icon name="pin" size={15} className="gold" /> {shop.area}, {shop.city}</span>}
        </div>
        <a className="btn btn-ghost" href={`#/shops/${shopId}/queue/tv`}><Icon name="tv" size={16} />TV display</a>
      </div>
      {error && <Banner kind="error">{error}</Banner>}

      <div className="queue-stats">
        <div className="card stat gold"><div className="v">{queue ? waiting.length : '–'}</div><div className="k">Waiting</div></div>
        <div className="card stat"><div className="v">{queue ? serving.length : '–'}</div><div className="k">In chairs</div></div>
        <div className="card stat"><div className="v">{queue ? queue.barbersOnShift : '–'}</div><div className="k">Barbers on shift</div></div>
      </div>

      <div className="queue-layout">
        <QueueBoard shopId={shopId} token={token} queue={queue} myEntryId={myEntryId} />
        <aside className="summary stack">
          {isCustomer && (
            mine ? (
              <section className="card card-pad glow stack">
                <span className="eyebrow">Your ticket</span>
                <div className="row between">
                  <span className="display gold ticket-big">#{mine.ticket}</span>
                  <span className={`pill ${mine.status.toLowerCase()}`}>{mine.status === 'IN_CHAIR' ? 'In the chair' : 'Waiting'}</span>
                </div>
                <p className="text-2">
                  {mine.status === 'IN_CHAIR'
                    ? `You're with ${mine.barberName}. Enjoy!`
                    : myPosition === 1 ? "You're next. Head to the shop now." : `${myPosition - 1} ahead of you.`}
                </p>
                {mine.status === 'WAITING' && (
                  <p className="muted small">
                    Estimated wait: <strong>{mine.estimatedWaitMinutes === null ? 'unknown' : `${mine.estimatedWaitMinutes} min`}</strong>. This page updates by itself.
                  </p>
                )}
              </section>
            ) : (
              <section className="card card-pad stack">
                <h3>Join the queue</h3>
                <p className="muted small">No appointment? Take a ticket now and walk in when it's your turn.</p>
                <label className="field">Service
                  <select value={serviceId ?? ''} onChange={(e) => setServiceId(Number(e.target.value))}>
                    {services.map((s) => <option key={s.id} value={s.id}>{s.name} · {duration(s.durationMinutes)} · {priceText(s.priceDisplay)}</option>)}
                  </select>
                </label>
                <button className="primary btn-block btn-lg" onClick={join} disabled={!serviceId || busy}>
                  <Icon name="plus" size={18} />{busy ? 'Joining…' : 'Join the queue'}
                </button>
              </section>
            )
          )}
          <section className="card card-pad info-list">
            <h3>How the queue works</h3>
            <span className="line"><Icon name="list" />Tickets are served in order, by the first free barber.</span>
            <span className="line"><Icon name="bolt" />Everything on this page updates live, no need to refresh.</span>
            <span className="line"><Icon name="calendar" />Rather not wait? <a href={`#/shops/${shopId}`}>Book a time</a> instead.</span>
          </section>
        </aside>
      </div>
    </main>
  )
}
