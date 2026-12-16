import { useState, type FormEvent } from 'react'
import type { MyBooking, ShopSummary } from '../api/types'
import { useAuth } from '../authContext'
import { greeting, plural } from '../format'
import { useMyBookings, useShops } from '../hooks'
import { Icon, type IconName } from '../icons'
import { go } from '../router'
import { shopDateTime } from '../time'
import { Banner, Cover, ShopCardSkeletons } from '../ui'
import { ShopCard } from './ShopCard'

const CITY_ORDER = ['Noida', 'Delhi', 'Gurugram']

/** Logged-in home: a greeting with search, your next appointment, shops open now, and the cities. */
export function HomePage() {
  const { session } = useAuth()
  const token = session?.token ?? null
  const isCustomer = session?.user.role === 'CUSTOMER'
  const shops = useShops(token)
  const bookings = useMyBookings(token, isCustomer)
  // Read the clock once, when the page opens (reading it on every render would make rendering impure).
  const [openedAt] = useState(() => Date.now())
  const [search, setSearch] = useState('')

  function submit(event: FormEvent) {
    event.preventDefault()
    go(`/shops${search.trim() ? `?q=${encodeURIComponent(search.trim())}` : ''}`)
  }

  const openNow = (shops.data ?? []).filter((s) => s.barbersOnShift > 0)
  const featured = [...openNow].sort((a, b) => b.barbersOnShift - a.barbersOnShift).slice(0, 8)
  const firstName = session?.user.name.split(' ')[0] ?? ''

  return (
    <main className="page fade-in">
      <section className="welcome">
        <div className="card hello">
          <span className="eyebrow">{greeting(new Date(openedAt).getHours())}, {firstName}</span>
          <h1 className="display">Ready for a fresh look?</h1>
          <p className="text-2">
            {shops.data
              ? `${plural(shops.data.length, 'shop')} across ${CITY_ORDER.join(', ')}. ${openNow.length} open right now.`
              : 'Finding shops near you…'}
          </p>
          <form className="quick-search" onSubmit={submit} role="search">
            <div className="input-icon">
              <Icon name="search" />
              <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search a shop, area or sector…" aria-label="Search shops" />
            </div>
            <button type="submit" className="primary">Search</button>
          </form>
        </div>
        {isCustomer
          ? <NextUp bookings={bookings.data} now={openedAt} />
          : <StaffCard />}
      </section>

      {shops.error && <div className="section"><Banner kind="error">{shops.error}</Banner></div>}

      <section className="section">
        <div className="section-head">
          <div className="stack-sm">
            <span className="eyebrow">Open right now</span>
            <h2>Walk in or book the next free chair</h2>
          </div>
          <a href="#/shops" className="btn btn-ghost">See all shops <Icon name="arrowRight" size={16} /></a>
        </div>
        {!shops.data && !shops.error && <ShopCardSkeletons count={3} />}
        {shops.data && featured.length === 0 && <p className="muted">No shop is open at this hour. Book ahead for tomorrow.</p>}
        <div className="shop-grid">
          {featured.map((shop) => <ShopCard key={shop.id} shop={shop} />)}
        </div>
      </section>

      {shops.data && (
        <section className="section">
          <div className="section-head">
            <div className="stack-sm">
              <span className="eyebrow">Cities</span>
              <h2>Browse by city</h2>
            </div>
          </div>
          <div className="city-grid">
            {CITY_ORDER.map((city, i) => <CityCard key={city} city={city} index={i} shops={shops.data ?? []} />)}
          </div>
        </section>
      )}

      <section className="section">
        <div className="feature-grid">
          <Tip icon="hourglass" title="Holds last 5 minutes" text="When you pick a time it's yours while you confirm. No one else can take it." />
          <Tip icon="bell" title="Join a waitlist" text="Day full? Join the waitlist and we'll hold a freed slot for you." />
          <Tip icon="tv" title="Walk-in queue" text="Every shop has a live queue. Join from your phone and watch your turn." />
          <Tip icon="shield" title="No double bookings" text="Even when a thousand people tap the same slot, only one gets it." />
        </div>
      </section>
    </main>
  )
}

function CityCard({ city, index, shops }: { city: string; index: number; shops: ShopSummary[] }) {
  const inCity = shops.filter((s) => s.city === city)
  const areas = [...new Set(inCity.map((s) => s.area).filter(Boolean))]
  return (
    <a className="city-card" href={`#/shops?city=${encodeURIComponent(city)}`}>
      <Cover id={index * 3 + 3} name={city} />
      <div className="label">
        <h3>{city}</h3>
        <p>{plural(inCity.length, 'shop')} · {areas.slice(0, 3).join(' · ')}{areas.length > 3 ? ' …' : ''}</p>
      </div>
    </a>
  )
}

function NextUp({ bookings, now }: { bookings: MyBooking[] | null; now: number }) {
  const upcoming = (bookings ?? [])
    .filter((b) => (b.status === 'CONFIRMED' || b.status === 'HELD') && new Date(b.end).getTime() > now)
    .sort((a, b) => a.start.localeCompare(b.start))
  const next = upcoming[0]
  return (
    <div className="card next-up">
      <span className="eyebrow">Your next appointment</span>
      {!bookings && <div className="skeleton sk-block" />}
      {bookings && !next && (
        <>
          <h3>Nothing booked yet</h3>
          <p className="muted small">Pick a shop and grab a time. It takes less than a minute.</p>
          <a href="#/shops" className="btn btn-primary">Find a slot</a>
        </>
      )}
      {next && (
        <>
          <div className="row">
            <Icon name="calendar" size={22} className="gold" />
            <h3 className="grow">{shopDateTime(next.start, next.timezone)}</h3>
            <span className={`pill ${next.status.toLowerCase()}`}>{next.status === 'HELD' ? 'Confirm now' : 'Confirmed'}</span>
          </div>
          <p className="text-2">{next.serviceName} with <strong>{next.barberName}</strong></p>
          <p className="muted small"><Icon name="store" size={14} className="gold" /> {next.shopName}</p>
          <div className="row">
            <a href="#/bookings" className="btn btn-ghost btn-sm">All bookings</a>
            <a href={`#/shops/${next.shopId}`} className="btn btn-quiet btn-sm">View shop</a>
          </div>
          {upcoming.length > 1 && <p className="tiny muted">+ {plural(upcoming.length - 1, 'more upcoming booking')}</p>}
        </>
      )}
    </div>
  )
}

function StaffCard() {
  return (
    <div className="card next-up">
      <span className="eyebrow">Your shop</span>
      <h3>Today's bookings, shifts and walk-ins</h3>
      <p className="muted small">See who's coming in, edit your weekly hours and run the live walk-in queue.</p>
      <a href="#/dashboard" className="btn btn-primary">Open dashboard <Icon name="arrowRight" size={16} /></a>
    </div>
  )
}

function Tip({ icon, title, text }: { icon: IconName; title: string; text: string }) {
  return (
    <div className="card feature">
      <div className="ico"><Icon name={icon} size={22} /></div>
      <h3>{title}</h3>
      <p>{text}</p>
    </div>
  )
}
