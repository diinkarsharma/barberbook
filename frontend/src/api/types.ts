// Shapes of the JSON the backend sends. Keep in sync with the Java records (see Swagger UI: /swagger-ui.html).

export type Role = 'CUSTOMER' | 'BARBER' | 'OWNER'

export interface UserView {
  id: number
  email: string
  name: string
  role: Role
}

export interface AuthResponse {
  accessToken: string
  tokenType: 'Bearer'
  expiresAt: string
  user: UserView
}

export interface Shop {
  id: number
  name: string
  timezone: string
  city: string | null
  area: string | null
  address: string | null
  tagline: string | null
}

/** GET /shops and /shops/{id}: the shop plus facts for its card, computed "now" in the shop's time zone. */
export interface ShopSummary extends Shop {
  barberCount: number
  serviceCount: number
  /** Cheapest service in rupees, or null. */
  priceFrom: number | null
  /** Barbers working right now (not on a break). 0 = closed now. */
  barbersOnShift: number
  /** Today's hours, "10:00" / "21:30", or null if closed all day. */
  opensAt: string | null
  closesAt: string | null
}

export interface Barber {
  id: number
  shopId: number
  displayName: string
  specialty: string | null
}

export interface Service {
  id: number
  shopId: number
  name: string
  durationMinutes: number
  priceDisplay: string
}

export interface Slot {
  start: string
  end: string
}

export interface SlotsResponse {
  barberId: number
  serviceId: number
  date: string
  timezone: string
  durationMinutes: number
  slots: Slot[]
}

export type BookingStatus = 'HELD' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED' | 'COMPLETED'

export interface HoldResponse {
  bookingId: number
  barberId: number
  serviceId: number
  start: string
  end: string
  status: BookingStatus
  holdExpiresAt: string
}

export type WaitlistStatus = 'WAITING' | 'OFFERED' | 'BOOKED' | 'CANCELLED'

export interface WaitlistEntry {
  id: number
  shopId: number
  shopName: string
  barberId: number | null
  barberName: string | null
  serviceId: number
  serviceName: string
  date: string
  status: WaitlistStatus
  offeredBookingId: number | null
  joinedAt: string
}

export interface WaitlistOffer {
  entryId: number
  bookingId: number
  start: string
  end: string
  holdExpiresAt: string
}

export interface StaffView {
  barber: Barber | null
  shops: Shop[]
}

export interface DayViewBooking {
  id: number
  status: BookingStatus
  start: string
  end: string
  holdExpiresAt: string | null
  serviceName: string
  customerName: string
}

export interface DayView {
  barberId: number
  barberName: string
  date: string
  timezone: string
  bookings: DayViewBooking[]
}

export type DayOfWeek = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY'

export interface WeeklyBlock {
  id: number
  barberId: number
  dayOfWeek: DayOfWeek
  startTime: string
  endTime: string
}

export type QueueStatus = 'WAITING' | 'IN_CHAIR' | 'DONE' | 'LEFT'

export interface QueueEntry {
  entryId: number
  ticket: number
  displayName: string
  serviceName: string
  durationMinutes: number
  status: QueueStatus
  barberName: string | null
  estimatedWaitMinutes: number | null
}

export interface QueueView {
  shopId: number
  barbersOnShift: number
  computedAt: string
  entries: QueueEntry[]
}

export interface JoinQueueResponse {
  entryId: number
  ticket: number
  queue: QueueView
}

export interface MyBooking {
  id: number
  status: BookingStatus
  start: string
  end: string
  holdExpiresAt: string | null
  shopId: number
  shopName: string
  timezone: string
  barberId: number
  barberName: string
  serviceId: number
  serviceName: string
}

/** RFC 9457 problem details, plus our stable "code" and optional field errors. */
export interface Problem {
  type?: string
  title?: string
  status: number
  detail?: string
  instance?: string
  code?: string
  errors?: { field: string; message: string }[]
}
