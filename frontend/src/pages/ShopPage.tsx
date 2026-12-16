import { useCallback, useEffect, useMemo, useState } from 'react'
import { ApiError, api, messageOf, withOneRetry } from '../api/client'
import type { Barber, HoldResponse, Service, ShopSummary, Slot, SlotsResponse, WaitlistEntry } from '../api/types'
import { useAuth } from '../authContext'
import { duration, openState, plural, priceText } from '../format'
import { Icon, type IconName } from '../icons'
import { useToast } from '../toastContext'
import { addDays, dateParts, longDate, shopDateTime, shopHour, shopTime, shopToday } from '../time'
import { Avatar, BackLink, Banner, Cover, Empty } from '../ui'
import { HoldPanel } from './HoldPanel'

const DAYS_AHEAD = 14

type Done = { hold: HoldResponse; barber: Barber; service: Service }

/** A shop: pick a service, a barber, a day and a time; hold it; confirm before the countdown ends. */
export function ShopPage({ shopId }: { shopId: number }) {
  const { session } = useAuth()
  const token = session?.token ?? null
  const toast = useToast()
  const [shop, setShop] = useState<ShopSummary | null>(null)
  const [barbers, setBarbers] = useState<Barber[]>([])
  const [services, setServices] = useState<Service[]>([])
  const [serviceId, setServiceId] = useState<number | null>(null)
  const [barberId, setBarberId] = useState<number | null>(null)
  const [date, setDate] = useState('')
  const [slots, setSlots] = useState<SlotsResponse | null>(null)
  const [picked, setPicked] = useState<string | null>(null)
  const [hold, setHold] = useState<HoldResponse | null>(null)
  const [done, setDone] = useState<Done | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    Promise.all([
      api<ShopSummary>(`/shops/${shopId}`, { token }),
      api<Barber[]>(`/shops/${shopId}/barbers`, { token }),
      api<Service[]>(`/shops/${shopId}/services`, { token }),
    ]).then(([s, b, sv]) => {
      setShop(s)
      setBarbers(b)
      // Cheapest first reads better on a menu; the most common service (Haircut) is picked to start with.
      const sorted = [...sv].sort((x, y) => (priceOf(x) - priceOf(y)) || x.name.localeCompare(y.name))
      setServices(sorted)
      setServiceId((sorted.find((x) => x.name === 'Haircut') ?? sorted[0])?.id ?? null)
      setBarberId(b[0]?.id ?? null)
      setDate(shopToday(s.timezone))
    }).catch((e) => setError(messageOf(e)))
  }, [shopId, token])

  const loadSlots = useCallback(async () => {
    if (!barberId || !serviceId || !date) return
    try {
      const response = await api<SlotsResponse>(`/barbers/${barberId}/slots?serviceId=${serviceId}&date=${date}`, { token })
      setSlots(response)
      setPicked((current) => (current && response.slots.some((s) => s.start === current) ? current : null))
    } catch (e) {
      setSlots(null)
      setError(messageOf(e))
    }
  }, [barberId, serviceId, date, token])

  // Fetching from the API IS synchronising with an external system; the state updates happen after the response
  // arrives, not synchronously. The linter can't see through the async function, so this one rule is silenced here.
  useEffect(() => {
    // oxlint-disable-next-line react/set-state-in-effect
    loadSlots()
  }, [loadSlots])

  const barber = barbers.find((b) => b.id === barberId) ?? null
  const service = services.find((s) => s.id === serviceId) ?? null
  const canBook = session?.user.role === 'CUSTOMER'

  async function placeHold() {
    if (!barberId || !serviceId || !picked) return
    setBusy(true)
    setError(null)
    // One key per tap. withOneRetry resends with the SAME key if the network drops, so at most one hold is made.
    const key = crypto.randomUUID()
    try {
      setHold(await withOneRetry(() => api<HoldResponse>('/holds', {
        method: 'POST', token, idempotencyKey: key, body: { barberId, serviceId, start: picked },
      })))
      window.scrollTo({ top: 0, behavior: 'smooth' })
    } catch (e) {
      if (e instanceof ApiError && e.code === 'SLOT_TAKEN') {
        toast('Someone just took that time. Here are the times that are still free.', 'info')
        setPicked(null)
        await loadSlots()
      } else {
        toast(messageOf(e), 'error')
      }
    } finally {
      setBusy(false)
    }
  }

  if (error && !shop) {
    return <main className="page"><BackLink href="#/shops">All shops</BackLink><Banner kind="error">{error}</Banner></main>
  }
  if (!shop) {
    return (
      <main className="page" aria-busy="true">
        <div className="skeleton sk-hero" />
        <div className="book-layout"><div className="skeleton sk-hero" /><div className="skeleton sk-hero" /></div>
      </main>
    )
  }

  const state = openState(shop)

  return (
    <main className="page fade-in">
      <BackLink href="#/shops">All shops</BackLink>
      <section className="shop-hero">
        <Cover id={shop.id} name={shop.name}>
          <div className="title">
            <span className={`pill ${state.open ? 'green' : 'no-dot'}`}>{state.label}</span>
            <h1>{shop.name}</h1>
            {(shop.area || shop.city) && <span className="place"><Icon name="pin" size={16} />{[shop.area, shop.city].filter(Boolean).join(', ')}</span>}
          </div>
        </Cover>
        <div className="bar">
          {shop.tagline && <span className="fact grow text-2">{shop.tagline}</span>}
          <span className="fact"><Icon name="users" />{plural(shop.barberCount, 'barber')}</span>
          <span className="fact"><Icon name="chair" />{shop.barbersOnShift} working now</span>
          <a className="btn btn-ghost btn-sm" href={`#/shops/${shop.id}/queue`}><Icon name="list" size={16} />Walk-in queue</a>
        </div>
      </section>

      {done ? (
        <Receipt done={done} shop={shop} onAgain={() => { setDone(null); setPicked(null); loadSlots() }} />
      ) : hold && barber && service ? (
        <div className="section">
          <HoldPanel hold={hold} token={token ?? ''} timezone={shop.timezone} barberName={barber.displayName}
                     serviceName={service.name} price={priceText(service.priceDisplay)}
                     onFinished={(outcome) => {
                       if (outcome === 'confirmed') {
                         setDone({ hold, barber, service })
                         toast('Booking confirmed. See you soon!', 'success')
                       }
                       setHold(null)
                       setPicked(null)
                       loadSlots()
                     }} />
        </div>
      ) : (
        <div className="book-layout">
          <div className="stack">
            <section className="card step-card">
              <StepTitle n={1} done={!!service} title="Choose a service" />
              <div className="option-grid">
                {services.map((s) => (
                  <button key={s.id} className="option" aria-pressed={s.id === serviceId} onClick={() => { setServiceId(s.id); setPicked(null) }}>
                    <span className="top"><span>{s.name}</span><span className="price">{priceText(s.priceDisplay)}</span></span>
                    <span className="sub"><Icon name="clock" size={14} />{duration(s.durationMinutes)}</span>
                  </button>
                ))}
              </div>
            </section>

            <section className="card step-card">
              <StepTitle n={2} done={!!barber} title="Pick your barber" />
              <div className="option-grid">
                {barbers.map((b) => (
                  <button key={b.id} className="option barber" aria-pressed={b.id === barberId} onClick={() => { setBarberId(b.id); setPicked(null) }}>
                    <Avatar name={b.displayName} hueKey={b.id} />
                    <span className="stack-sm grow">
                      <strong>{b.displayName}</strong>
                      {b.specialty && <span className="sub">{b.specialty}</span>}
                    </span>
                  </button>
                ))}
              </div>
              {barbers.length === 0 && <p className="muted">This shop has no barbers yet.</p>}
            </section>

            <section className="card step-card">
              <StepTitle n={3} done={!!picked} title="Pick a day and time" />
              <DateStrip today={shopToday(shop.timezone)} value={date} onChange={(d) => { setDate(d); setPicked(null) }} />
              <hr className="divider" />
              <SlotPicker slots={slots} timezone={shop.timezone} picked={picked} onPick={setPicked} disabled={!canBook || busy} date={date} />
            </section>

            {canBook && service && (
              <WaitlistCard token={token} barber={barber} serviceId={service.id} date={date} />
            )}
          </div>

          <aside className="summary">
            <section className="card card-pad">
              <h3>Your booking</h3>
              <div className="summary-list">
                <div className="item"><span>Service</span><span>{service ? `${service.name} · ${duration(service.durationMinutes)}` : '—'}</span></div>
                <div className="item"><span>Barber</span><span>{barber?.displayName ?? '—'}</span></div>
                <div className="item"><span>Day</span><span>{date ? longDate(date) : '—'}</span></div>
                <div className="item"><span>Time</span><span>{picked ? shopTime(picked, shop.timezone) : 'Pick a time'}</span></div>
              </div>
              <div className="summary-total"><span className="muted">Pay at the shop</span><strong>{service ? priceText(service.priceDisplay) : '—'}</strong></div>
              {canBook ? (
                <button className="primary btn-block btn-lg" disabled={!picked || busy} onClick={placeHold}>
                  {busy ? 'Holding…' : picked ? `Hold ${shopTime(picked, shop.timezone)} for 5 min` : 'Pick a time first'}
                </button>
              ) : (
                <p className="muted small">You're logged in as {session?.user.role.toLowerCase()}. Only customers can book.</p>
              )}
              <p className="tiny muted center section-tight">The time is held for you while you confirm. Free cancellation.</p>
            </section>
            <ShopInfo shop={shop} />
          </aside>
        </div>
      )}

      <section className="section">
        <div className="section-head">
          <div className="stack-sm"><span className="eyebrow">The team</span><h2>Meet the barbers</h2></div>
        </div>
        <div className="barber-list">
          {barbers.map((b) => (
            <div key={b.id} className="card barber-tile">
              <Avatar name={b.displayName} hueKey={b.id} size="lg" />
              <div className="stack-sm">
                <h3>{b.displayName}</h3>
                <span className="muted small">{b.specialty ?? 'Barber'}</span>
              </div>
            </div>
          ))}
        </div>
      </section>
    </main>
  )
}

function priceOf(service: Service): number {
  const match = /([\d,]+)/.exec(service.priceDisplay)
  return match ? Number(match[1].replace(/,/g, '')) : Number.MAX_SAFE_INTEGER
}

function StepTitle({ n, done, title }: { n: number; done: boolean; title: string }) {
  return (
    <div className="step-title">
      <span className={done ? 'n done' : 'n'}>{done ? <Icon name="check" size={15} /> : n}</span>
      <h3>{title}</h3>
    </div>
  )
}

function DateStrip({ today, value, onChange }: { today: string; value: string; onChange: (date: string) => void }) {
  const days = useMemo(() => Array.from({ length: DAYS_AHEAD }, (_, i) => addDays(today, i)), [today])
  return (
    <div className="date-strip" role="group" aria-label="Day">
      {days.map((d, i) => {
        const p = dateParts(d)
        return (
          <button key={d} aria-pressed={d === value} onClick={() => onChange(d)} aria-label={longDate(d)}>
            <span className="dow">{i === 0 ? 'Today' : i === 1 ? 'Tmrw' : p.dow}</span>
            <span className="dom">{p.dom}</span>
            <span className="mon">{p.mon}</span>
          </button>
        )
      })}
    </div>
  )
}

const PARTS: { key: string; label: string; icon: IconName; test: (h: number) => boolean }[] = [
  { key: 'morning', label: 'Morning', icon: 'sunrise', test: (h) => h < 12 },
  { key: 'afternoon', label: 'Afternoon', icon: 'sun', test: (h) => h >= 12 && h < 17 },
  { key: 'evening', label: 'Evening', icon: 'moonStars', test: (h) => h >= 17 },
]

function SlotPicker({ slots, timezone, picked, onPick, disabled, date }: {
  slots: SlotsResponse | null; timezone: string; picked: string | null; onPick: (start: string) => void; disabled: boolean; date: string
}) {
  if (!slots || slots.date !== date) {
    return <div className="slots" aria-busy="true">{Array.from({ length: 12 }, (_, i) => <div key={i} className="skeleton sk-line" />)}</div>
  }
  if (slots.slots.length === 0) {
    return (
      <Empty icon="calendar" title="No free times on this day">
        This barber is fully booked or not working on {longDate(date)}. Try another day, another barber, or join the waitlist below.
      </Empty>
    )
  }
  const groups = PARTS.map((part) => ({ ...part, items: slots.slots.filter((s: Slot) => part.test(shopHour(s.start, timezone))) }))
    .filter((g) => g.items.length > 0)
  return (
    <div>
      {groups.map((g) => (
        <div key={g.key} className="slot-group">
          <h4><Icon name={g.icon} size={15} />{g.label} <span className="muted">· {g.items.length}</span></h4>
          <div className="slots">
            {g.items.map((slot) => (
              <button key={slot.start} className="slot" aria-pressed={slot.start === picked} disabled={disabled} onClick={() => onPick(slot.start)}>
                {shopTime(slot.start, timezone)}
              </button>
            ))}
          </div>
        </div>
      ))}
    </div>
  )
}

function WaitlistCard({ token, barber, serviceId, date }: { token: string | null; barber: Barber | null; serviceId: number; date: string }) {
  const toast = useToast()
  const [anyBarber, setAnyBarber] = useState(false)
  const [joined, setJoined] = useState<string | null>(null)

  async function join() {
    try {
      const entry = await api<WaitlistEntry>('/waitlist', {
        method: 'POST', token, body: { barberId: anyBarber ? null : barber?.id ?? null, serviceId, date },
      })
      const text = `You're on the waitlist for ${longDate(entry.date)} (${entry.barberName ?? 'any barber'}).`
      setJoined(text)
      toast(text, 'success')
    } catch (e) {
      toast(messageOf(e), e instanceof ApiError && e.code === 'ALREADY_ON_WAITLIST' ? 'info' : 'error')
    }
  }

  return (
    <section className="card step-card">
      <div className="row between">
        <div className="stack-sm grow">
          <h3><Icon name="bell" size={17} className="gold" /> Nothing that suits you?</h3>
          <p className="muted small">
            Join the waitlist for {date ? longDate(date) : 'this day'}. If a matching time frees up, it's held for you for
            10 minutes and you get a message.
          </p>
          {joined && <p className="small gold">{joined} <a href="#/bookings">See My bookings</a></p>}
        </div>
        <div className="row">
          <label className="check">
            <input type="checkbox" checked={anyBarber} onChange={(e) => setAnyBarber(e.target.checked)} />
            Any barber
          </label>
          <button className="ghost" onClick={join}>Join waitlist</button>
        </div>
      </div>
    </section>
  )
}

function ShopInfo({ shop }: { shop: ShopSummary }) {
  return (
    <section className="card card-pad info-list section-tight">
      <h3>About the shop</h3>
      {shop.address && <span className="line"><Icon name="pin" />{shop.address}</span>}
      <span className="line"><Icon name="clock" />{shop.opensAt ? `Today ${shop.opensAt}–${shop.closesAt}` : 'Closed today'}</span>
      <span className="line"><Icon name="wallet" />Pay at the shop: cash or UPI</span>
      <span className="line"><Icon name="info" />Times are shown on the shop's clock ({shop.timezone}).</span>
      <a className="btn btn-ghost btn-sm" href={`#/shops/${shop.id}/queue`}><Icon name="list" size={16} />Join the walk-in queue</a>
    </section>
  )
}

function Receipt({ done, shop, onAgain }: { done: Done; shop: ShopSummary; onAgain: () => void }) {
  return (
    <section className="card receipt section fade-in">
      <div className="success-mark"><Icon name="check" size={42} /></div>
      <span className="eyebrow">Booking confirmed</span>
      <h2>See you soon!</h2>
      <div className="summary-list">
        <div className="item"><span>Where</span><span>{shop.name}</span></div>
        <div className="item"><span>When</span><span>{shopDateTime(done.hold.start, shop.timezone)}</span></div>
        <div className="item"><span>Service</span><span>{done.service.name} · {duration(done.service.durationMinutes)}</span></div>
        <div className="item"><span>Barber</span><span>{done.barber.displayName}</span></div>
        <div className="item"><span>Price</span><span>{priceText(done.service.priceDisplay)} at the shop</span></div>
      </div>
      <div className="row">
        <a className="btn btn-primary" href="#/bookings">My bookings</a>
        <button className="ghost" onClick={onAgain}>Book another</button>
      </div>
    </section>
  )
}
