import { useCallback, useEffect, useState } from 'react'
import { ApiError, api, messageOf, withOneRetry } from '../api/client'
import type { MyBooking, WaitlistEntry, WaitlistOffer } from '../api/types'
import { useAuth } from '../authContext'
import { useSubscription } from '../liveContext'
import { Icon } from '../icons'
import { useToast } from '../toastContext'
import { longDate, shopDateParts, shopTime } from '../time'
import { Banner, Empty, LineSkeletons } from '../ui'

type Tab = 'upcoming' | 'past' | 'waitlist'

/** Your bookings (confirm offers, cancel) and your waitlist entries (leave). Refreshes on live pushes. */
export function MyBookingsPage() {
  const { session } = useAuth()
  const token = session?.token ?? ''
  const toast = useToast()
  const [bookings, setBookings] = useState<MyBooking[] | null>(null)
  const [waitlist, setWaitlist] = useState<WaitlistEntry[]>([])
  const [banner, setBanner] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [tab, setTab] = useState<Tab>('upcoming')
  // One idempotency key per booking's Confirm action, kept across re-renders and retries.
  const [confirmKeys] = useState(() => new Map<number, string>())
  // "Now", refreshed every 15 s, decides which buttons to show. Reading the clock during render would be impure.
  const [now, setNow] = useState<number | null>(null)
  useEffect(() => {
    const tick = () => setNow(Date.now())
    const timer = setInterval(tick, 15_000)
    const first = setTimeout(tick, 0)
    return () => { clearInterval(timer); clearTimeout(first) }
  }, [])

  const reload = useCallback(() => {
    Promise.all([api<MyBooking[]>('/bookings/me', { token }), api<WaitlistEntry[]>('/waitlist/me', { token })])
      .then(([b, w]) => { setBookings(b); setWaitlist(w); setError(null) })
      .catch((e) => setError(messageOf(e)))
  }, [token])
  useEffect(reload, [reload])

  useSubscription('/user/queue/waitlist', (body) => {
    const offer = body as WaitlistOffer
    setBanner(`A slot opened up for you! Confirm it before ${new Date(offer.holdExpiresAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}.`)
    setTab('upcoming')
    reload()
  })
  useSubscription('/user/queue/bookings', () => {
    toast('One of your holds has expired.', 'info')
    reload()
  })

  async function act(booking: MyBooking, action: 'confirm' | 'cancel') {
    try {
      if (action === 'confirm') {
        const key = confirmKeys.get(booking.id) ?? crypto.randomUUID()
        confirmKeys.set(booking.id, key)
        await withOneRetry(() => api(`/bookings/${booking.id}/confirm`, { method: 'POST', token, idempotencyKey: key }))
        toast('Booking confirmed.', 'success')
        setBanner(null)
      } else {
        await api(`/bookings/${booking.id}/cancel`, { method: 'POST', token })
        toast('Booking cancelled. The time goes to the next person on the waitlist, if any.', 'info')
      }
    } catch (e) {
      toast(e instanceof ApiError && e.code === 'HOLD_EXPIRED' ? 'That hold has already expired.' : messageOf(e), 'error')
    }
    reload()
  }

  async function leave(entry: WaitlistEntry) {
    try {
      await api(`/waitlist/${entry.id}`, { method: 'DELETE', token })
      toast('You left the waitlist.', 'info')
    } catch (e) {
      toast(messageOf(e), 'error')
    }
    reload()
  }

  const isUpcoming = (b: MyBooking) => now !== null && (b.status === 'CONFIRMED' || b.status === 'HELD') && new Date(b.end).getTime() > now
  const upcoming = (bookings ?? []).filter(isUpcoming).sort((a, b) => a.start.localeCompare(b.start))
  const past = (bookings ?? []).filter((b) => !isUpcoming(b)).sort((a, b) => b.start.localeCompare(a.start))
  const activeWaitlist = waitlist.filter((w) => w.status === 'WAITING' || w.status === 'OFFERED')

  return (
    <main className="page fade-in">
      <div className="section-head">
        <div className="stack-sm">
          <span className="eyebrow">Your chair, your time</span>
          <h1>My bookings</h1>
        </div>
        <a href="#/shops" className="btn btn-primary"><Icon name="plus" size={16} />New booking</a>
      </div>

      {banner && <Banner>{banner}</Banner>}
      {error && <Banner kind="error">{error}</Banner>}

      <div className="tabs" role="tablist">
        <TabButton id="upcoming" tab={tab} setTab={setTab} label="Upcoming" count={upcoming.length} />
        <TabButton id="past" tab={tab} setTab={setTab} label="Past & cancelled" count={past.length} />
        <TabButton id="waitlist" tab={tab} setTab={setTab} label="Waitlist" count={activeWaitlist.length} />
      </div>

      {!bookings && !error && <LineSkeletons count={4} />}

      {bookings && tab === 'upcoming' && (
        upcoming.length === 0
          ? <div className="card"><Empty icon="calendar" title="No upcoming bookings" action={<a href="#/shops" className="btn btn-primary">Find a slot</a>}>
              When you book a chair it shows up here, with a reminder of where and when.
            </Empty></div>
          : <div className="booking-list">{upcoming.map((b) => <BookingRow key={b.id} booking={b} now={now} onAct={act} />)}</div>
      )}

      {bookings && tab === 'past' && (
        past.length === 0
          ? <div className="card"><Empty icon="clock" title="Nothing here yet">Finished, cancelled and expired bookings appear here.</Empty></div>
          : <div className="booking-list">{past.map((b) => <BookingRow key={b.id} booking={b} now={now} onAct={act} past />)}</div>
      )}

      {bookings && tab === 'waitlist' && (
        activeWaitlist.length === 0
          ? <div className="card"><Empty icon="bell" title="You're not on any waitlist">
              On a shop page, pick a full day and tap "Join waitlist". If a time frees up, it's held for you.
            </Empty></div>
          : <div className="booking-list">
              {activeWaitlist.map((w) => (
                <div key={w.id} className="card booking">
                  <div className="date-block">
                    <div className="m">{new Intl.DateTimeFormat('en-GB', { month: 'short', timeZone: 'UTC' }).format(new Date(`${w.date}T00:00:00Z`))}</div>
                    <div className="d">{Number(w.date.slice(8, 10))}</div>
                    <div className="w">any time</div>
                  </div>
                  <div className="what">
                    <strong>{w.serviceName} with {w.barberName ?? 'any barber'}</strong>
                    <span className="muted small"><Icon name="store" size={14} className="gold" /> {w.shopName} · {longDate(w.date)}</span>
                  </div>
                  <span className={`pill ${w.status.toLowerCase()}`}>{w.status === 'OFFERED' ? 'Offer waiting' : 'Waiting'}</span>
                  <div className="actions">
                    {w.status === 'OFFERED' && <button className="primary sm" onClick={() => setTab('upcoming')}>See offer</button>}
                    {w.status === 'WAITING' && <button className="ghost sm" onClick={() => leave(w)}>Leave</button>}
                  </div>
                </div>
              ))}
            </div>
      )}
    </main>
  )
}

function TabButton({ id, tab, setTab, label, count }: { id: Tab; tab: Tab; setTab: (t: Tab) => void; label: string; count: number }) {
  return (
    <button role="tab" aria-selected={tab === id} onClick={() => setTab(id)}>
      {label} <span className="count">{count}</span>
    </button>
  )
}

function BookingRow({ booking: b, now, onAct, past }: {
  booking: MyBooking; now: number | null; onAct: (b: MyBooking, action: 'confirm' | 'cancel') => void; past?: boolean
}) {
  const p = shopDateParts(b.start, b.timezone)
  const canConfirm = b.status === 'HELD' && b.holdExpiresAt && now !== null && new Date(b.holdExpiresAt).getTime() > now
  const canCancel = b.status === 'CONFIRMED' && now !== null && new Date(b.start).getTime() > now
  return (
    <div className={`card booking ${past ? 'past' : ''}`}>
      <div className="date-block">
        <div className="m">{p.mon}</div>
        <div className="d">{p.dom}</div>
        <div className="w">{p.dow}</div>
      </div>
      <div className="what">
        <strong>{b.serviceName} with {b.barberName}</strong>
        <span className="text-2 small"><Icon name="clock" size={14} className="gold" /> {shopTime(b.start, b.timezone)}–{shopTime(b.end, b.timezone)}</span>
        <a className="muted small" href={`#/shops/${b.shopId}`}><Icon name="store" size={14} className="gold" /> {b.shopName}</a>
      </div>
      <span className={`pill ${b.status.toLowerCase()}`}>{b.status === 'HELD' ? 'Needs confirming' : b.status.toLowerCase()}</span>
      <div className="actions">
        {canConfirm && <button className="primary sm" onClick={() => onAct(b, 'confirm')}><Icon name="check" size={15} />Confirm</button>}
        {canCancel && <button className="danger sm" onClick={() => onAct(b, 'cancel')}>Cancel</button>}
      </div>
    </div>
  )
}
