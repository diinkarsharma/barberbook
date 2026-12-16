package com.barberbook.shop;

/**
 * A shop plus the facts the browse pages show on its card, all computed "now" in the shop's own time zone.
 *
 * @param barberCount    active barbers
 * @param priceFrom      cheapest service in rupees, or null if no service has a number in its price
 * @param barbersOnShift barbers working at this moment and not on a break; 0 means "closed now"
 * @param opensAt        today's earliest shift start ("10:00"), or null if nobody works today
 * @param closesAt       today's latest shift end ("21:00"), or null if nobody works today
 */
public record ShopSummary(long id, String name, String timezone, String city, String area, String address,
                          String tagline, int barberCount, int serviceCount, Integer priceFrom, int barbersOnShift,
                          String opensAt, String closesAt) {
}
