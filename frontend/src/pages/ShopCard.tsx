import type { ShopSummary } from '../api/types'
import { openState, plural, rupees } from '../format'
import { Icon } from '../icons'
import { Cover } from '../ui'

export function ShopCard({ shop }: { shop: ShopSummary }) {
  const state = openState(shop)
  return (
    <a className="shop-card fade-in" href={`#/shops/${shop.id}`}>
      <Cover id={shop.id} name={shop.name}>
        <span className={`pill ${state.open ? 'green' : 'no-dot'}`}>{state.open ? 'Open now' : 'Closed'}</span>
        {shop.priceFrom !== null && <span className="price-tag">from {rupees(shop.priceFrom)}</span>}
      </Cover>
      <div className="body">
        <span className="name">{shop.name}</span>
        {(shop.area || shop.city) && (
          <span className="place"><Icon name="pin" size={15} />{[shop.area, shop.city].filter(Boolean).join(', ')}</span>
        )}
        {shop.tagline && <p className="tagline">{shop.tagline}</p>}
        <div className="meta">
          <span><Icon name="users" size={15} />{plural(shop.barberCount, 'barber')}</span>
          <span><Icon name="clock" size={15} />{shop.opensAt ? `${shop.opensAt}–${shop.closesAt}` : 'Closed today'}</span>
        </div>
      </div>
    </a>
  )
}
