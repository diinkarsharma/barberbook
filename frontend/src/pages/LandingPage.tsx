import { useState, type FormEvent } from 'react'
import { messageOf } from '../api/client'
import { useAuth } from '../authContext'
import { Icon, type IconName } from '../icons'
import { go } from '../router'
import { Cover } from '../ui'

// Demo logins for trying the app locally (password = DEMO_PASSWORD in .env). Clicking one fills the email.
const DEMO_ACCOUNTS = [
  { email: 'ravi@barberbook.local', label: 'Ravi', role: 'customer' },
  { email: 'priya@barberbook.local', label: 'Priya', role: 'customer' },
  { email: 'arjun@barberbook.local', label: 'Arjun', role: 'barber' },
  { email: 'meera@barberbook.local', label: 'Meera', role: 'owner' },
]

const CITIES = [
  { name: 'Noida', id: 1, areas: 'Sector 18 · 50 · 62 · 93 · 137 · 150' },
  { name: 'Delhi', id: 2, areas: 'Hauz Khas · CP · Saket · Rajouri Garden · Lajpat Nagar' },
  { name: 'Gurugram', id: 3, areas: 'Cyber Hub · Golf Course Rd · Sector 29 · Sohna Rd' },
]

const FEATURES: { icon: IconName; title: string; text: string }[] = [
  { icon: 'shield', title: 'Never double-booked', text: 'Two people can never get the same chair at the same time. The database guarantees it.' },
  { icon: 'hourglass', title: 'Held while you decide', text: 'Pick a time and it is yours for 5 minutes while you confirm.' },
  { icon: 'bell', title: 'Waitlist that works', text: 'If someone cancels, the slot is offered to you automatically.' },
  { icon: 'tv', title: 'Live walk-in queue', text: 'See your place in line and the wait, updating live on your phone.' },
]

export function LandingPage() {
  return (
    <main className="fade-in">
      <section className="hero">
        <div className="container hero-grid">
          <div>
            <span className="eyebrow">Barbershops across Delhi NCR</span>
            <h1>Your next <em>great cut</em>, booked in seconds.</h1>
            <p className="lead">
              Find a barber near you, see real free times, and lock a chair before someone else does.
              Or join the walk-in queue and watch your turn come up live.
            </p>
            <div className="cta">
              <button className="primary btn-lg" onClick={() => scrollToId('auth')}>Get started <Icon name="arrowRight" size={18} /></button>
              <button className="ghost btn-lg" onClick={() => scrollToId('how')}>How it works</button>
            </div>
            <div className="hero-points">
              <span><Icon name="check" size={16} /> Free to book</span>
              <span><Icon name="check" size={16} /> Instant confirmation</span>
              <span><Icon name="check" size={16} /> Live queue</span>
            </div>
          </div>
          <AuthCard />
        </div>
      </section>

      <section className="container section" id="how">
        <div className="section-head">
          <div className="stack-sm">
            <span className="eyebrow">How it works</span>
            <h2>Three taps to a fresh fade</h2>
          </div>
        </div>
        <div className="steps">
          <Step n={1} title="Pick a shop" text="Browse shops by city and area. See who is open right now and prices up front." />
          <Step n={2} title="Choose your barber and time" text="Pick a service and a barber, then any free time in the next two weeks." />
          <Step n={3} title="Confirm and show up" text="Your slot is held for 5 minutes while you confirm. Then just walk in." />
        </div>
      </section>

      <section className="container section">
        <div className="section-head">
          <div className="stack-sm">
            <span className="eyebrow">Cities</span>
            <h2>Find a chair near you</h2>
          </div>
        </div>
        <div className="city-grid">
          {CITIES.map((city) => (
            <a key={city.name} className="city-card" href="#/login" onClick={(e) => { e.preventDefault(); scrollToId('auth') }}>
              <Cover id={city.id * 3} name={city.name} />
              <div className="label">
                <h3>{city.name}</h3>
                <p>{city.areas}</p>
              </div>
            </a>
          ))}
        </div>
      </section>

      <section className="container section">
        <div className="feature-grid">
          {FEATURES.map((f) => (
            <div key={f.title} className="card feature">
              <div className="ico"><Icon name={f.icon} size={22} /></div>
              <h3>{f.title}</h3>
              <p>{f.text}</p>
            </div>
          ))}
        </div>
      </section>
    </main>
  )
}

// The app uses the URL hash for pages, so in-page "#section" links can't be used; scroll instead.
function scrollToId(id: string) {
  document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'center' })
  document.getElementById(id)?.querySelector<HTMLInputElement>('input')?.focus({ preventScroll: true })
}

function Step({ n, title, text }: { n: number; title: string; text: string }) {
  return (
    <div className="card step">
      <div className="step-num">{n}</div>
      <h3>{title}</h3>
      <p className="muted small">{text}</p>
    </div>
  )
}

function AuthCard() {
  const { login, register } = useAuth()
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError(null)
    try {
      if (mode === 'login') await login(email, password)
      else await register(name, email, password)
      go('/')
    } catch (e) {
      setError(messageOf(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="card auth-card" id="auth">
      <h2>{mode === 'login' ? 'Welcome back' : 'Create your account'}</h2>
      <p className="muted small">{mode === 'login' ? 'Log in to book your next appointment.' : 'It takes ten seconds. No card needed.'}</p>
      <form onSubmit={submit} className="stack auth-form" aria-label={mode === 'login' ? 'Log in' : 'Sign up'}>
        {mode === 'register' && (
          <label className="field">Name
            <input value={name} onChange={(e) => setName(e.target.value)} required maxLength={100} autoComplete="name" placeholder="Your name" />
          </label>
        )}
        <label className="field">Email
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required autoComplete="email" placeholder="you@example.com" />
        </label>
        <label className="field">Password
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} required
                 minLength={mode === 'register' ? 8 : undefined} maxLength={64}
                 autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
                 placeholder={mode === 'register' ? 'At least 8 characters' : '••••••••'} />
        </label>
        {error && <p className="inline-error" role="alert"><Icon name="alert" size={16} />{error}</p>}
        <button type="submit" className="primary btn-block btn-lg" disabled={busy}>
          {busy ? 'Please wait…' : mode === 'login' ? 'Log in' : 'Create account'}
        </button>
      </form>
      <p className="muted small center">
        {mode === 'login' ? 'New here? ' : 'Already have an account? '}
        <button type="button" className="link" onClick={() => { setMode(mode === 'login' ? 'register' : 'login'); setError(null) }}>
          {mode === 'login' ? 'Create an account' : 'Log in'}
        </button>
      </p>
      {mode === 'login' && (
        <>
          <hr className="divider" />
          <p className="tiny muted">Try a demo account (password: DEMO_PASSWORD from your .env)</p>
          <div className="demo-accounts">
            {DEMO_ACCOUNTS.map((a) => (
              <button key={a.email} type="button" onClick={() => setEmail(a.email)}>
                {a.label}&nbsp;<span>· {a.role}</span>
              </button>
            ))}
          </div>
        </>
      )}
    </div>
  )
}
