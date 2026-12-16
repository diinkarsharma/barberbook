import { api, messageOf } from '../api/client'
import type { QueueEntry, QueueStatus, QueueView } from '../api/types'
import { Icon } from '../icons'
import { useToast } from '../toastContext'
import { Empty, LineSkeletons, LiveBadge } from '../ui'

interface Props {
  shopId: number
  token: string
  queue: QueueView | null
  /** Applies the snapshot a staff action returns, so the screen updates without waiting for the push. */
  onQueue?: (queue: QueueView) => void
  /** Show staff buttons. seatBarberId = whose chair "Take" puts people in (an owner must pick a barber). */
  staff?: { seatBarberId: number | null }
  /** Highlights "you" in the list (a customer's own entry). */
  myEntryId?: number | null
}

/** The live walk-in queue of one shop: who's in a chair now, and who's waiting, with estimated waits. */
export function QueueBoard({ shopId, token, queue, onQueue, staff, myEntryId }: Props) {
  const toast = useToast()

  async function move(entry: QueueEntry, status: QueueStatus) {
    try {
      const next = await api<QueueView>(`/shops/${shopId}/queue/${entry.entryId}/status`, {
        method: 'POST', token, body: { status, barberId: staff?.seatBarberId ?? null },
      })
      onQueue?.(next)
      const verb = status === 'IN_CHAIR' ? 'is in the chair' : status === 'DONE' ? 'is done' : 'left the queue'
      toast(`#${entry.ticket} ${entry.displayName} ${verb}.`, status === 'LEFT' ? 'info' : 'success')
    } catch (e) {
      toast(messageOf(e), 'error')
    }
  }

  const serving = queue?.entries.filter((e) => e.status === 'IN_CHAIR') ?? []
  const waiting = queue?.entries.filter((e) => e.status === 'WAITING') ?? []

  return (
    <section className="card card-pad queue-section">
      <div className="card-head">
        <div className="stack-sm">
          <h2>Walk-in queue</h2>
          {queue && (
            <span className="muted small">
              {queue.barbersOnShift === 0 ? 'No barber on shift right now, so waits can\'t be estimated.' : `${queue.barbersOnShift} barber${queue.barbersOnShift === 1 ? '' : 's'} on shift`}
            </span>
          )}
        </div>
        <LiveBadge />
      </div>

      {!queue && <LineSkeletons count={3} />}

      {queue && queue.entries.length === 0 && (
        <div className="queue-empty">
          <Empty icon="chair" title="Nobody waiting">
            {staff ? 'When a customer joins from their phone, they appear here instantly.' : 'Be the first: join and walk straight into a chair.'}
          </Empty>
        </div>
      )}

      {serving.length > 0 && (
        <>
          <h3><Icon name="chair" size={15} />In the chair now</h3>
          <ul className="queue-list">
            {serving.map((e) => (
              <li key={e.entryId} className={`queue-item serving ${e.entryId === myEntryId ? 'me' : ''}`}>
                <span className="tk">#{e.ticket}</span>
                <span className="who">
                  <strong>{e.displayName}{e.entryId === myEntryId && ' (you)'}</strong>
                  <span className="muted small">{e.serviceName} · with {e.barberName}</span>
                </span>
                <span className="pill in_chair">In chair</span>
                {staff && <button className="success sm" onClick={() => move(e, 'DONE')}><Icon name="check" size={15} />Done</button>}
              </li>
            ))}
          </ul>
        </>
      )}

      {waiting.length > 0 && (
        <>
          <h3><Icon name="hourglass" size={15} />Waiting · {waiting.length}</h3>
          <ul className="queue-list">
            {waiting.map((e) => (
              <li key={e.entryId} className={`queue-item ${e.entryId === myEntryId ? 'me' : ''}`}>
                <span className="tk">#{e.ticket}</span>
                <span className="who">
                  <strong>{e.displayName}{e.entryId === myEntryId && ' (you)'}</strong>
                  <span className="muted small">{e.serviceName} · {e.durationMinutes} min</span>
                </span>
                <span className="wait">{e.estimatedWaitMinutes === null ? 'Wait —' : e.estimatedWaitMinutes === 0 ? 'Next up' : `~${e.estimatedWaitMinutes} min`}</span>
                {staff && (
                  <span className="row-sm">
                    <button className="primary sm" onClick={() => move(e, 'IN_CHAIR')} disabled={staff.seatBarberId === null}
                            title={staff.seatBarberId === null ? 'Pick a barber first' : 'Seat in this barber\'s chair'}>
                      <Icon name="chair" size={15} />Take
                    </button>
                    <button className="ghost sm" onClick={() => move(e, 'LEFT')}>Left</button>
                  </span>
                )}
              </li>
            ))}
          </ul>
        </>
      )}

      <p className="tiny muted section-tight">Wait = first free chair + everyone ahead, shared between the barbers on shift. It's an estimate.</p>
    </section>
  )
}
