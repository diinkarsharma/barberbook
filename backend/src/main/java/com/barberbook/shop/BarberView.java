package com.barberbook.shop;

/** What the API shows about a barber. The linked login account (userId) stays internal. specialty may be null. */
public record BarberView(long id, long shopId, String displayName, String specialty) {

    public static BarberView of(Barber barber) {
        return new BarberView(barber.getId(), barber.getShopId(), barber.getDisplayName(), barber.getSpecialty());
    }
}
