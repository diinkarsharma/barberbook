import { useMemo, useState } from 'react'
import type { ShopSummary } from '../api/types'
import { useAuth } from '../authContext'
import { plural } from '../format'
import { useShops } from '../hooks'
import { Icon } from '../icons'
import { replaceQuery } from '../router'
import { Banner, Empty, ShopCardSkeletons } from '../ui'
import { ShopCard } from './ShopCard'

const CITIES = ['All', 'Noida', 'Delhi', 'Gurugram'] as const
type Sort = 'recommended' | 'name' | 'price-asc' | 'price-desc'

/** Explore: every shop, with search, city filter, "open now" and sorting. Filters are kept in the URL. */
export function ShopsPage({ initialQuery }: { initialQuery: URLSearchParams }) {
  const { session } = useAuth()
  const shops = useShops(session?.token ?? null)
  const [search, setSearch] = useState(initialQuery.get('q') ?? '')
  const [city, setCity] = useState<string>(initialQuery.get('city') ?? 'All')
  const [openOnly, setOpenOnly] = useState(initialQuery.get('open') === '1')
  const [sort, setSort] = useState<Sort>('recommended')

  function update(next: { q?: string; city?: string; open?: boolean }) {
    const q = next.q ?? search
    const c = next.city ?? city
    const o = next.open ?? openOnly
    replaceQuery('/shops', { q: q || null, city: c === 'All' ? null : c, open: o ? '1' : null })
  }

  const visible = useMemo(() => filterAndSort(shops.data ?? [], search, city, openOnly, sort), [shops.data, search, city, openOnly, sort])

  return (
    <main className="page fade-in">
      <div className="explore-head">
        <div className="stack-sm">
          <span className="eyebrow">Explore</span>
          <h1>Find your barber</h1>
        </div>
        <div className="toolbar">
          <div className="input-icon">
            <Icon name="search" />
            <input value={search} placeholder="Search by name, area or sector (e.g. 137)…" aria-label="Search shops"
                   onChange={(e) => { setSearch(e.target.value); update({ q: e.target.value }) }} />
          </div>
          <div className="segmented" role="group" aria-label="City">
            {CITIES.map((c) => (
              <button key={c} aria-pressed={city === c} onClick={() => { setCity(c); update({ city: c }) }}>{c}</button>
            ))}
          </div>
          <button className="toggle-chip" aria-pressed={openOnly} onClick={() => { setOpenOnly(!openOnly); update({ open: !openOnly }) }}>
            <span className={openOnly ? 'live-dot on' : 'live-dot'} /> Open now
          </button>
          <select value={sort} onChange={(e) => setSort(e.target.value as Sort)} aria-label="Sort">
            <option value="recommended">Recommended</option>
            <option value="name">Name A–Z</option>
            <option value="price-asc">Price: low to high</option>
            <option value="price-desc">Price: high to low</option>
          </select>
        </div>
        {shops.data && (
          <span className="result-count">
            {plural(visible.length, 'shop')}{city !== 'All' ? ` in ${city}` : ''}{openOnly ? ', open now' : ''}
          </span>
        )}
      </div>

      {shops.error && <Banner kind="error">{shops.error}</Banner>}
      {!shops.data && !shops.error && <ShopCardSkeletons count={9} />}
      {shops.data && visible.length === 0 && (
        <div className="card">
          <Empty icon="search" title="No shops match"
                 action={<button className="ghost" onClick={() => { setSearch(''); setCity('All'); setOpenOnly(false); update({ q: '', city: 'All', open: false }) }}>Clear filters</button>}>
            Try another area, or turn off "Open now" to see shops you can book for later.
          </Empty>
        </div>
      )}
      <div className="shop-grid">
        {visible.map((shop) => <ShopCard key={shop.id} shop={shop} />)}
      </div>
    </main>
  )
}

function filterAndSort(shops: ShopSummary[], search: string, city: string, openOnly: boolean, sort: Sort): ShopSummary[] {
  const words = search.toLowerCase().split(/\s+/).filter(Boolean)
  const matches = shops.filter((s) => {
    if (city !== 'All' && s.city !== city) return false
    if (openOnly && s.barbersOnShift === 0) return false
    const text = [s.name, s.area, s.city, s.address, s.tagline].filter(Boolean).join(' ').toLowerCase()
    return words.every((w) => text.includes(w))
  })
  const price = (s: ShopSummary) => s.priceFrom ?? Number.MAX_SAFE_INTEGER
  switch (sort) {
    case 'name': return matches.sort((a, b) => a.name.localeCompare(b.name))
    case 'price-asc': return matches.sort((a, b) => price(a) - price(b))
    case 'price-desc': return matches.sort((a, b) => (b.priceFrom ?? -1) - (a.priceFrom ?? -1))
    // Open shops first (most barbers working first), then by name.
    default: return matches.sort((a, b) => (b.barbersOnShift > 0 ? 1 : 0) - (a.barbersOnShift > 0 ? 1 : 0)
      || b.barbersOnShift - a.barbersOnShift || a.name.localeCompare(b.name))
  }
}
