import type { ReactNode } from 'react'
import { hueOf, initials } from './format'
import { Icon, type IconName } from './icons'
import { useLiveConnected } from './liveContext'

export function Avatar({ name, size, hueKey }: { name: string; size?: 'sm' | 'lg' | 'xl'; hueKey?: number | string }) {
  return <span className={`avatar ${size ?? ''} ${hueOf(hueKey ?? name)}`} aria-hidden="true">{initials(name)}</span>
}

/** A generated shop "photo": a colour gradient with a pin-stripe pattern and the shop's monogram. */
export function Cover({ id, name, className, children }: { id: number; name: string; className?: string; children?: ReactNode }) {
  return (
    <div className={`cover ${hueOf(id)} ${className ?? ''}`}>
      <span className="monogram" aria-hidden="true">{initials(name)}</span>
      {children}
    </div>
  )
}

export function LiveBadge() {
  const live = useLiveConnected()
  return (
    <span className={live ? 'live-badge on' : 'live-badge'} title={live ? 'Live updates are on' : 'Reconnecting to live updates'}>
      <span className={live ? 'live-dot on' : 'live-dot'} />
      {live ? 'Live' : 'Reconnecting…'}
    </span>
  )
}

export function Empty({ icon, title, children, action }: { icon: IconName; title: string; children?: ReactNode; action?: ReactNode }) {
  return (
    <div className="empty">
      <div className="ico"><Icon name={icon} size={28} /></div>
      <h3>{title}</h3>
      {children && <p>{children}</p>}
      {action}
    </div>
  )
}

export function Banner({ kind = 'info', children }: { kind?: 'info' | 'error'; children: ReactNode }) {
  return (
    <div className={`banner ${kind === 'error' ? 'error' : ''}`} role={kind === 'error' ? 'alert' : 'status'}>
      <Icon name={kind === 'error' ? 'alert' : 'bell'} size={20} />
      <div className="grow">{children}</div>
    </div>
  )
}

export function ShopCardSkeletons({ count = 6 }: { count?: number }) {
  return (
    <div className="shop-grid" aria-busy="true" aria-label="Loading shops">
      {Array.from({ length: count }, (_, i) => <div key={i} className="skeleton sk-card" />)}
    </div>
  )
}

export function LineSkeletons({ count = 3 }: { count?: number }) {
  return (
    <div className="stack-sm" aria-busy="true">
      {Array.from({ length: count }, (_, i) => <div key={i} className="skeleton sk-block" />)}
    </div>
  )
}

export function BackLink({ href, children }: { href: string; children: ReactNode }) {
  return <a className="back" href={href}><Icon name="chevronLeft" size={16} />{children}</a>
}
