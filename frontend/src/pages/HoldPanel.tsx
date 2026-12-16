import { useEffect, useState } from 'react'
import { ApiError, api, messageOf, withOneRetry } from '../api/client'
import type { HoldResponse, MyBooking } from '../api/types'
import { Icon } from '../icons'
import { mmss, shopDateTime } from '../time'

interface Props {
  hold: HoldResponse
  token: string
  timezone: string
  barberName: string
  serviceName: string
  price: string
  onFinished: (outcome: 'confirmed' | 'expired' | 'dismissed') => void
}

const RADIUS = 64
const CIRCUMFERENCE = 2 * Math.PI * RADIUS

/**
 * A slot on hold: a countdown ring to holdExpiresAt and a Confirm button.
 * The countdown is a convenience; the server decides. If the phone's clock is a little off, a late confirm
 * just gets 409 HOLD_EXPIRED and we show that.
 */
export function HoldPanel({ hold, token, timezone, barberName, serviceName, price, onFinished }: Props) {
  const [total] = useState(() => Math.max(1, secondsUntil(hold.holdExpiresAt)))
  const [secondsLeft, setSecondsLeft] = useState(() => secondsUntil(hold.holdExpiresAt))
  const [state, setState] = useState<'holding' | 'confirming' | 'expired'>('holding')
  const [error, setError] = useState<string | null>(null)
  // One key per "Confirm" action, made once: a retry or a double-click reuses it, so the server confirms once.
  const [confirmKey] = useState(() => crypto.randomUUID())

  useEffect(() => {
    if (state !== 'holding' && state !== 'confirming') return
    const timer = setInterval(() => {
      const left = secondsUntil(hold.holdExpiresAt)
      setSecondsLeft(left)
      if (left <= 0 && state === 'holding') setState('expired')
    }, 1000)
    return () => clearInterval(timer)
  }, [hold.holdExpiresAt, state])

  async function confirm() {
    setState('confirming')
    setError(null)
    try {
      await withOneRetry(() => api<MyBooking>(`/bookings/${hold.bookingId}/confirm`, {
        method: 'POST', token, idempotencyKey: confirmKey,
      }))
      onFinished('confirmed')
    } catch (e) {
      if (e instanceof ApiError && (e.code === 'HOLD_EXPIRED' || e.code === 'BOOKING_STATE_CONFLICT')) {
        setState('expired')
      } else {
        setState('holding')
        setError(messageOf(e))
      }
    }
  }

  const when = shopDateTime(hold.start, timezone)

  if (state === 'expired') {
    return (
      <section className="card receipt fade-in">
        <div className="success-mark warn"><Icon name="hourglass" size={38} /></div>
        <h2>Your hold ran out</h2>
        <p className="muted">The 5 minutes for {when} are over and the time was released. Pick a time again.</p>
        <button className="primary" onClick={() => onFinished('expired')}>Choose another time</button>
      </section>
    )
  }

  const fraction = Math.max(0, Math.min(1, secondsLeft / total))
  const urgent = secondsLeft < 60

  return (
    <section className="card hold glow fade-in" aria-label="Slot on hold">
      <div className={urgent ? 'ring urgent' : 'ring'}>
        <svg viewBox="0 0 148 148" aria-hidden="true">
          <circle className="track" cx="74" cy="74" r={RADIUS} fill="none" strokeWidth="8" />
          <circle className="progress" cx="74" cy="74" r={RADIUS} fill="none" strokeWidth="8" strokeLinecap="round"
                  strokeDasharray={CIRCUMFERENCE} strokeDashoffset={CIRCUMFERENCE * (1 - fraction)} />
        </svg>
        <div className="label" aria-live="polite">
          <div><strong>{mmss(secondsLeft)}</strong><span>left to confirm</span></div>
        </div>
      </div>
      <div className="stack">
        <div className="stack-sm">
          <span className="eyebrow">Held for you</span>
          <h2>{serviceName} with {barberName}</h2>
          <p className="text-2"><Icon name="calendar" size={15} className="gold" /> {when} · {price}</p>
        </div>
        <p className="muted small">Nobody else can book this time while the timer runs. Confirm to make it yours.</p>
        {error && <p className="inline-error" role="alert"><Icon name="alert" size={16} />{error}</p>}
        <div className="row">
          <button className="primary btn-lg" onClick={confirm} disabled={state === 'confirming'}>
            <Icon name="check" size={18} />{state === 'confirming' ? 'Confirming…' : 'Confirm booking'}
          </button>
          <button className="quiet" onClick={() => onFinished('dismissed')} disabled={state === 'confirming'}>
            Pick a different time
          </button>
        </div>
      </div>
    </section>
  )
}

function secondsUntil(instant: string): number {
  return (new Date(instant).getTime() - Date.now()) / 1000
}
