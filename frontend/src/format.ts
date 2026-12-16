import type { ShopSummary } from './api/types'

// Small display helpers shared by the pages.

/** A stable colour (hue-0 ... hue-7 in index.css) for a shop or person, picked from its id or name. */
export function hueOf(key: number | string): string {
  const n = typeof key === 'number' ? key : [...key].reduce((sum, ch) => (sum * 31 + ch.charCodeAt(0)) >>> 0, 7)
  return `hue-${n % 8}`
}

/** "The Razor Room" -> "RR", "Arjun" -> "AR". Skips small words like "the" and "&". */
export function initials(name: string): string {
  const words = name.replace(/[^\p{L}\p{N}\s]/gu, ' ').split(/\s+/).filter((w) => w && !/^(the|and|of)$/i.test(w))
  if (words.length === 0) return '?'
  if (words.length === 1) return words[0].slice(0, 2).toUpperCase()
  return (words[0][0] + words[1][0]).toUpperCase()
}

const RUPEES = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 0 })

/** 1800 -> "₹1,800". */
export function rupees(amount: number): string {
  return RUPEES.format(amount)
}

/** Price text from the API ("Rs 300") shown the Indian way ("₹300"). Other text is shown as it is. */
export function priceText(display: string): string {
  const match = /^\s*(?:Rs\.?|INR|₹)\s*([\d,]+)\s*$/i.exec(display)
  return match ? rupees(Number(match[1].replace(/,/g, ''))) : display
}

/** The number in a price text, for adding up a total. null if there is none. */
export function priceNumber(display: string): number | null {
  const match = /([\d,]+)/.exec(display)
  return match ? Number(match[1].replace(/,/g, '')) : null
}

/** 45 -> "45 min", 90 -> "1 h 30 min". */
export function duration(minutes: number): string {
  if (minutes < 60) return `${minutes} min`
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

/** "Good morning" / "Good afternoon" / "Good evening" for the hour of the day. */
export function greeting(hour: number): string {
  if (hour < 12) return 'Good morning'
  if (hour < 17) return 'Good afternoon'
  return 'Good evening'
}

export function plural(n: number, one: string, many = `${one}s`): string {
  return `${n} ${n === 1 ? one : many}`
}

/** Open now, or when it opens/closes today, from the shop summary. */
export function openState(shop: ShopSummary): { open: boolean; label: string } {
  if (shop.barbersOnShift > 0) return { open: true, label: shop.closesAt ? `Open · till ${shop.closesAt}` : 'Open now' }
  if (shop.opensAt) return { open: false, label: `Closed · hours ${shop.opensAt}–${shop.closesAt}` }
  return { open: false, label: 'Closed today' }
}
