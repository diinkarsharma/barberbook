import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api, messageOf } from '../api/client'
import type { Barber, DayOfWeek, DayView, Shop, StaffView, WeeklyBlock } from '../api/types'
import { useAuth } from '../authContext'
import { useQueue } from '../hooks'
import { Icon } from '../icons'
import { useToast } from '../toastContext'
import { addDays, longDate, shopTime, shopToday } from '../time'
import { Avatar, Banner, Empty, LineSkeletons } from '../ui'
import { QueueBoard } from './QueueBoard'

const DAYS: DayOfWeek[] = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']
const dayName = (d: DayOfWeek) => d.charAt(0) + d.slice(1).toLowerCase()

/** For barbers and owners: the day's bookings, the walk-in queue controls, and the weekly shift editor. */
export function DashboardPage() {
  const { session } = useAuth()
  const token = session?.token ?? ''
  const [staff, setStaff] = useState<StaffView | null>(null)
  const [shop, setShop] = useState<Shop | null>(null)
  const [barbers, setBarbers] = useState<Barber[]>([])
  const [barberId, setBarberId] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api<StaffView>('/staff/me', { token }).then((s) => {
      setStaff(s)
      setShop(s.shops[0] ?? null)
      if (s.barber) setBarberId(s.barber.id)
    }).catch((e) => setError(messageOf(e)))
  }, [token])

  // Owners pick one of their shop's barbers; a barber always works on themself.
  useEffect(() => {
    if (!shop || staff?.barber) return
    api<Barber[]>(`/shops/${shop.id}/barbers`, { token }).then((b) => {
      setBarbers(b)
      setBarberId(b[0]?.id ?? null)
    }).catch((e) => setError(messageOf(e)))
  }, [shop, staff, token])

  if (error) return <main className="page"><Banner kind="error">{error}</Banner></main>
  if (!staff) return <main className="page"><LineSkeletons count={5} /></main>
  if (!shop) {
    return <main className="page"><div className="card"><Empty icon="store" title="You have no shop yet">Ask an owner to add you as a barber.</Empty></div></main>
  }

  const barberName = staff.barber?.displayName ?? barbers.find((b) => b.id === barberId)?.displayName ?? ''

  return (
    <main className="page fade-in">
      <div className="dash-head">
        <div className="stack-sm">
          <span className="eyebrow">{staff.barber ? 'Barber dashboard' : 'Owner dashboard'}</span>
          <h1>{shop.name}</h1>
          {shop.area && <span className="muted"><Icon name="pin" size={15} className="gold" /> {shop.area}, {shop.city}</span>}
        </div>
        <div className="row">
          {staff.shops.length > 1 && (
            <div className="segmented" role="group" aria-label="Shop">
              {staff.shops.map((s) => <button key={s.id} aria-pressed={s.id === shop.id} onClick={() => setShop(s)}>{s.name}</button>)}
            </div>
          )}
          <a className="btn btn-ghost" href={`#/shops/${shop.id}/queue/tv`}><Icon name="tv" size={16} />Queue TV</a>
          <a className="btn btn-ghost" href={`#/shops/${shop.id}`}><Icon name="store" size={16} />Shop page</a>
        </div>
      </div>

      {!staff.barber && barbers.length > 0 && (
        <div className="section-tight stack-sm">
          <span className="tiny muted strong">WORKING ON</span>
          <div className="barber-picker" role="group" aria-label="Barber">
            {barbers.map((b) => (
              <button key={b.id} aria-pressed={b.id === barberId} onClick={() => setBarberId(b.id)}>
                <Avatar name={b.displayName} hueKey={b.id} size="sm" />{b.displayName}
              </button>
            ))}
          </div>
        </div>
      )}

      {barberId && <DashboardBody key={`${shop.id}-${barberId}`} shop={shop} barberId={barberId} barberName={barberName} token={token} />}
    </main>
  )
}

function DashboardBody({ shop, barberId, barberName, token }: { shop: Shop; barberId: number; barberName: string; token: string }) {
  const today = shopToday(shop.timezone)
  const [date, setDate] = useState(today)
  const [day, setDay] = useState<DayView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const { queue, setQueue } = useQueue(shop.id, token)

  useEffect(() => {
    api<DayView>(`/barbers/${barberId}/bookings?date=${date}`, { token })
      .then((d) => { setDay(d); setError(null) })
      .catch((e) => setError(messageOf(e)))
  }, [barberId, date, token])

  const showing = day?.date === date ? day : null
  const active = showing?.bookings.filter((b) => b.status === 'CONFIRMED' || b.status === 'HELD' || b.status === 'COMPLETED') ?? []
  const confirmed = active.filter((b) => b.status === 'CONFIRMED').length
  const held = active.filter((b) => b.status === 'HELD').length
  const waiting = queue?.entries.filter((e) => e.status === 'WAITING').length ?? 0

  return (
    <div className="section-tight">
      <div className="dash-stats section-tight">
        <div className="card stat gold"><div className="v">{showing ? active.length : '–'}</div><div className="k">Appointments</div></div>
        <div className="card stat"><div className="v">{showing ? confirmed : '–'}</div><div className="k">Confirmed</div></div>
        <div className="card stat"><div className="v">{showing ? held : '–'}</div><div className="k">On hold</div></div>
        <div className="card stat"><div className="v">{queue ? waiting : '–'}</div><div className="k">Walk-ins waiting</div></div>
      </div>

      <div className="dash-grid">
        <section className="card card-pad">
          <div className="card-head">
            <div className="stack-sm">
              <h2>{date === today ? 'Today' : longDate(date)}</h2>
              <span className="muted small">{barberName}'s appointments{date === today ? ` · ${longDate(date)}` : ''}</span>
            </div>
            <div className="row-sm">
              <button className="icon-btn" aria-label="Previous day" onClick={() => setDate(addDays(date, -1))}><Icon name="chevronLeft" size={16} /></button>
              <button className="ghost sm" onClick={() => setDate(today)} disabled={date === today}>Today</button>
              <button className="icon-btn" aria-label="Next day" onClick={() => setDate(addDays(date, 1))}><Icon name="chevronRight" size={16} /></button>
            </div>
          </div>
          {error && <Banner kind="error">{error}</Banner>}
          {!showing && !error && <LineSkeletons count={4} />}
          {showing && showing.bookings.length === 0 && (
            <Empty icon="calendar" title="No appointments">Nothing booked with {barberName} on this day yet.</Empty>
          )}
          {showing && showing.bookings.length > 0 && (
            <ol className="agenda">
              {showing.bookings.map((b) => (
                <li key={b.id} className={b.status.toLowerCase()}>
                  <span className="t">{shopTime(b.start, showing.timezone)}<span>{shopTime(b.end, showing.timezone)}</span></span>
                  <div className="block">
                    <div className="row">
                      <Avatar name={b.customerName} size="sm" />
                      <div className="stack-sm">
                        <strong>{b.customerName}</strong>
                        <span className="muted small">{b.serviceName}</span>
                      </div>
                    </div>
                    <span className={`pill ${b.status.toLowerCase()}`}>{b.status === 'HELD' ? 'On hold' : b.status.toLowerCase()}</span>
                  </div>
                </li>
              ))}
            </ol>
          )}
        </section>

        <QueueBoard shopId={shop.id} token={token} queue={queue} onQueue={setQueue} staff={{ seatBarberId: barberId }} />
      </div>

      <ShiftEditor barberId={barberId} barberName={barberName} token={token} />
    </div>
  )
}

function ShiftEditor({ barberId, barberName, token }: { barberId: number; barberName: string; token: string }) {
  const toast = useToast()
  const [shifts, setShifts] = useState<WeeklyBlock[] | null>(null)
  const [dayOfWeek, setDayOfWeek] = useState<DayOfWeek>('MONDAY')
  const [startTime, setStartTime] = useState('10:00')
  const [endTime, setEndTime] = useState('19:00')

  const reload = useCallback(() => {
    api<WeeklyBlock[]>(`/barbers/${barberId}/shifts`, { token }).then(setShifts).catch((e) => toast(messageOf(e), 'error'))
  }, [barberId, token, toast])
  useEffect(reload, [reload])

  async function add(event: FormEvent) {
    event.preventDefault()
    try {
      await api(`/barbers/${barberId}/shifts`, { method: 'POST', token, body: { dayOfWeek, startTime, endTime } })
      toast(`Added ${dayName(dayOfWeek)} ${startTime}–${endTime}.`, 'success')
      reload()
    } catch (e) {
      toast(messageOf(e), 'error')
    }
  }

  async function remove(shift: WeeklyBlock) {
    try {
      await api(`/barbers/${barberId}/shifts/${shift.id}`, { method: 'DELETE', token })
      toast(`Removed ${dayName(shift.dayOfWeek)} ${shift.startTime.slice(0, 5)}–${shift.endTime.slice(0, 5)}.`, 'info')
      reload()
    } catch (e) {
      toast(messageOf(e), 'error')
    }
  }

  return (
    <section className="card card-pad section">
      <div className="card-head">
        <div className="stack-sm">
          <h2>Weekly hours</h2>
          <span className="muted small">{barberName}'s regular shifts. Customers can only book inside these hours.</span>
        </div>
      </div>
      {!shifts && <LineSkeletons count={2} />}
      {shifts && (
        <div className="week">
          {DAYS.map((d) => {
            const todays = shifts.filter((s) => s.dayOfWeek === d)
            return (
              <div key={d} className="day">
                <span className="dn">{dayName(d).slice(0, 3)}</span>
                {todays.length === 0 && <span className="off">Day off</span>}
                {todays.map((s) => (
                  <span key={s.id} className="shift">
                    {s.startTime.slice(0, 5)}–{s.endTime.slice(0, 5)}
                    <button aria-label={`Remove ${dayName(d)} ${s.startTime.slice(0, 5)} shift`} onClick={() => remove(s)}>×</button>
                  </span>
                ))}
              </div>
            )
          })}
        </div>
      )}
      <form className="shift-form" onSubmit={add}>
        <label className="field">Day
          <select value={dayOfWeek} onChange={(e) => setDayOfWeek(e.target.value as DayOfWeek)}>
            {DAYS.map((d) => <option key={d} value={d}>{dayName(d)}</option>)}
          </select>
        </label>
        <label className="field">From<input type="time" value={startTime} onChange={(e) => setStartTime(e.target.value)} required /></label>
        <label className="field">To<input type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)} required /></label>
        <button type="submit" className="primary"><Icon name="plus" size={16} />Add shift</button>
      </form>
    </section>
  )
}
