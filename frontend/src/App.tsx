import { useEffect, type ReactNode } from 'react'
import { useAuth } from './authContext'
import { BrandMark, Icon } from './icons'
import { go, useRoute } from './router'
import { useTheme } from './theme'
import { Avatar, LiveBadge } from './ui'
import { DashboardPage } from './pages/DashboardPage'
import { HomePage } from './pages/HomePage'
import { LandingPage } from './pages/LandingPage'
import { MyBookingsPage } from './pages/MyBookingsPage'
import { QueuePage } from './pages/QueuePage'
import { QueueTvPage } from './pages/QueueTvPage'
import { ShopPage } from './pages/ShopPage'
import { ShopsPage } from './pages/ShopsPage'

export function App() {
  const { session, logout } = useAuth()
  const { path, query } = useRoute()
  const [theme, toggleTheme] = useTheme()

  // Side effects (changing the URL) belong in an effect, not in rendering.
  useEffect(() => {
    if (!session && path[0] !== 'login') go('/login')
    if (session && path[0] === 'login') go('/')
  }, [session, path])

  if (!session) {
    return (
      <>
        <TopBar theme={theme} onToggleTheme={toggleTheme} />
        <LandingPage />
        <Footer />
      </>
    )
  }

  const role = session.user.role
  const [first, second, third, fourth] = path
  const shopId = Number(second)

  // The TV board is a full-screen page with no header, for a screen in the shop.
  if (first === 'shops' && second && third === 'queue' && fourth === 'tv') {
    return <QueueTvPage key={second} shopId={shopId} />
  }

  let page
  if (first === 'shops' && second && third === 'queue') page = <QueuePage key={second} shopId={shopId} />
  else if (first === 'shops' && second) page = <ShopPage key={second} shopId={shopId} />
  else if (first === 'shops') page = <ShopsPage initialQuery={query} />
  else if (first === 'bookings' && role === 'CUSTOMER') page = <MyBookingsPage />
  else if (first === 'dashboard' && role !== 'CUSTOMER') page = <DashboardPage />
  else page = <HomePage />

  const active = (name: string) => (first ?? '') === name ? 'active' : undefined

  return (
    <>
      <TopBar theme={theme} onToggleTheme={toggleTheme}>
        <nav className="nav" aria-label="Main">
          <a href="#/" className={active('')}>Home</a>
          <a href="#/shops" className={active('shops')}>Explore</a>
          {role === 'CUSTOMER' && <a href="#/bookings" className={active('bookings')}>My bookings</a>}
          {role !== 'CUSTOMER' && <a href="#/dashboard" className={active('dashboard')}>Dashboard</a>}
        </nav>
        <div className="topbar-right">
          <span className="hide-sm"><LiveBadge /></span>
          <ThemeButton theme={theme} onToggle={toggleTheme} />
          <div className="user-chip">
            <Avatar name={session.user.name} size="sm" />
            <span className="who"><strong>{session.user.name}</strong><span>{role.toLowerCase()}</span></span>
            <button className="icon-btn" onClick={logout} aria-label="Log out" title="Log out"><Icon name="logout" size={16} /></button>
          </div>
        </div>
      </TopBar>
      {page}
      <Footer />
    </>
  )
}

function TopBar({ theme, onToggleTheme, children }: { theme: 'dark' | 'light'; onToggleTheme: () => void; children?: ReactNode }) {
  return (
    <header className="topbar">
      <div className="container topbar-inner">
        <a href="#/" className="brand" aria-label="BarberBook home">
          <BrandMark />
          <span className="brand-name">Barber<span>Book</span></span>
        </a>
        {children ?? (
          <>
            <span className="grow" />
            <ThemeButton theme={theme} onToggle={onToggleTheme} />
          </>
        )}
      </div>
    </header>
  )
}

function ThemeButton({ theme, onToggle }: { theme: 'dark' | 'light'; onToggle: () => void }) {
  const next = theme === 'dark' ? 'light' : 'dark'
  return (
    <button className="icon-btn" onClick={onToggle} aria-label={`Switch to ${next} theme`} title={`Switch to ${next} theme`}>
      <Icon name={theme === 'dark' ? 'sun' : 'moon'} size={17} />
    </button>
  )
}

function Footer() {
  return (
    <footer className="footer">
      <div className="container footer-inner">
        <span>© BarberBook · Book a chair in Noida, Delhi and Gurugram</span>
        <span className="tiny">Demo project: all shops, barbers and addresses are fictional.</span>
      </div>
    </footer>
  )
}
