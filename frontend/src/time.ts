// All times from the API are UTC instants. They're shown in the SHOP's time zone, which the API also sends,
// so a customer abroad still sees the time on the shop's clock.

export function shopTime(instant: string, timeZone: string): string {
  return new Intl.DateTimeFormat('en-GB', { timeZone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
    .format(new Date(instant))
}

export function shopDateTime(instant: string, timeZone: string): string {
  return new Intl.DateTimeFormat('en-GB', {
    timeZone, weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
  }).format(new Date(instant))
}

/** Today's date in the shop's time zone, as "yyyy-MM-dd" (the format the API expects). */
export function shopToday(timeZone: string): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' })
    .format(new Date())
}

/** "4:07" for 247 seconds. */
export function mmss(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds))
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`
}

/** "2026-12-16" + 3 days -> "2026-12-19". Pure calendar maths (UTC), so time zones and DST can't shift the day. */
export function addDays(date: string, days: number): string {
  const d = new Date(`${date}T00:00:00Z`)
  d.setUTCDate(d.getUTCDate() + days)
  return d.toISOString().slice(0, 10)
}

/** Parts for a date chip: { dow: "Wed", dom: "16", mon: "Dec" }. */
export function dateParts(date: string): { dow: string; dom: string; mon: string } {
  const d = new Date(`${date}T00:00:00Z`)
  const part = (options: Intl.DateTimeFormatOptions) => new Intl.DateTimeFormat('en-GB', { timeZone: 'UTC', ...options }).format(d)
  return { dow: part({ weekday: 'short' }), dom: part({ day: 'numeric' }), mon: part({ month: 'short' }) }
}

/** "Wednesday, 16 December" for a yyyy-MM-dd date. */
export function longDate(date: string): string {
  return new Intl.DateTimeFormat('en-GB', { timeZone: 'UTC', weekday: 'long', day: 'numeric', month: 'long' })
    .format(new Date(`${date}T00:00:00Z`))
}

/** The hour (0-23) of an instant on the shop's clock. */
export function shopHour(instant: string, timeZone: string): number {
  return Number(new Intl.DateTimeFormat('en-GB', { timeZone, hour: '2-digit', hourCycle: 'h23' }).format(new Date(instant)))
}

/** Day-of-month, short month and weekday of an instant on the shop's clock, for a date block. */
export function shopDateParts(instant: string, timeZone: string): { dow: string; dom: string; mon: string } {
  const part = (options: Intl.DateTimeFormatOptions) => new Intl.DateTimeFormat('en-GB', { timeZone, ...options }).format(new Date(instant))
  return { dow: part({ weekday: 'short' }), dom: part({ day: 'numeric' }), mon: part({ month: 'short' }) }
}
