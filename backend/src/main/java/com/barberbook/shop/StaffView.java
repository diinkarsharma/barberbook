package com.barberbook.shop;

import java.util.List;

/**
 * "Who am I as staff?" for the dashboard.
 * A barber: their own barber record and its shop. An owner: the shops they own (barber is null).
 */
public record StaffView(BarberView barber, List<ShopView> shops) {
}
