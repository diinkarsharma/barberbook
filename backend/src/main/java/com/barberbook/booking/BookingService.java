package com.barberbook.booking;

import com.barberbook.common.error.NotFoundException;
import com.barberbook.schedule.BarberAccessPolicy;
import com.barberbook.security.CurrentUser;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.ServiceOffering;
import com.barberbook.shop.ServiceOfferingRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import com.barberbook.user.UserAccount;
import com.barberbook.user.UserAccountRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Confirm, cancel, and the two read views (my bookings, barber's day). */
@Service
public class BookingService {

    private final BookingRepository bookings;
    private final BarberRepository barbers;
    private final ServiceOfferingRepository services;
    private final ShopRepository shops;
    private final UserAccountRepository users;
    private final BarberAccessPolicy barberAccess;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public BookingService(BookingRepository bookings, BarberRepository barbers, ServiceOfferingRepository services,
                          ShopRepository shops, UserAccountRepository users, BarberAccessPolicy barberAccess,
                          ApplicationEventPublisher events, Clock clock) {
        this.bookings = bookings;
        this.barbers = barbers;
        this.services = services;
        this.shops = shops;
        this.users = users;
        this.barberAccess = barberAccess;
        this.events = events;
        this.clock = clock;
    }

    /**
     * HELD -> CONFIRMED, only before hold_expires_at. saveAndFlush sends the UPDATE now, inside this method:
     * {@code UPDATE bookings SET status='CONFIRMED', version=v+1 WHERE id=? AND version=v}. If the sweeper or
     * the Redis listener changed the row since we read it, 0 rows match and @Version raises a conflict (409).
     */
    @Transactional
    public MyBookingView confirm(CurrentUser caller, long bookingId) {
        Booking booking = requireOwnBooking(caller, bookingId);
        booking.confirm(clock.instant());
        bookings.saveAndFlush(booking);
        events.publishEvent(new BookingEvents.Confirmed(booking.getId()));
        return toMyViews(List.of(booking)).getFirst();
    }

    /** CONFIRMED -> CANCELLED. The slot stops blocking time immediately (the constraint ignores CANCELLED). */
    @Transactional
    public MyBookingView cancel(CurrentUser caller, long bookingId) {
        Booking booking = requireOwnBooking(caller, bookingId);
        booking.cancel();
        bookings.saveAndFlush(booking);
        events.publishEvent(new BookingEvents.SlotFreed(booking.getId(), booking.getCustomerId(), booking.getBarberId(),
                booking.getServiceId(), booking.getStartAt(), booking.getEndAt(), BookingStatus.CANCELLED));
        return toMyViews(List.of(booking)).getFirst();
    }

    @Transactional(readOnly = true)
    public List<MyBookingView> myBookings(CurrentUser caller) {
        return toMyViews(bookings.findTop100ByCustomerIdOrderByStartAtDesc(caller.id()));
    }

    /** The barber's active bookings for one shop-local day. Barber themself, or the owner of their shop. */
    @Transactional(readOnly = true)
    public DayView dayView(CurrentUser caller, long barberId, LocalDate date) {
        Barber barber = barberAccess.requireCanManage(caller, barberId);
        Shop shop = shops.findById(barber.getShopId())
                .orElseThrow(() -> new NotFoundException("Shop", barber.getShopId()));
        ZoneId zone = shop.getTimezone();
        Instant dayStart = date.atStartOfDay(zone).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant();

        List<Booking> day = bookings.findActiveOverlapping(barberId, dayStart, dayEnd);
        Map<Long, ServiceOffering> serviceById = byId(services.findAllById(ids(day, Booking::getServiceId)),
                ServiceOffering::getId);
        Map<Long, UserAccount> customerById = byId(users.findAllById(ids(day, Booking::getCustomerId)),
                UserAccount::getId);

        List<DayViewBooking> entries = day.stream()
                .map(b -> new DayViewBooking(b.getId(), b.getStatus(), b.getStartAt(), b.getEndAt(),
                        b.getStatus() == BookingStatus.HELD ? b.getHoldExpiresAt() : null,
                        serviceById.get(b.getServiceId()).getName(),
                        customerById.get(b.getCustomerId()).getName()))
                .toList();
        return new DayView(barberId, barber.getDisplayName(), date, zone.getId(), entries);
    }

    // ----- helpers -----

    /** 404 for someone else's booking too: don't confirm that booking id X exists. */
    private Booking requireOwnBooking(CurrentUser caller, long bookingId) {
        return bookings.findById(bookingId)
                .filter(b -> b.getCustomerId() == caller.id())
                .orElseThrow(() -> new NotFoundException("Booking", bookingId));
    }

    /**
     * Adds barber, service and shop names. Loads each kind ONCE for all bookings (3 queries in total),
     * instead of 3 queries per booking: that would be the N+1 problem.
     */
    private List<MyBookingView> toMyViews(List<Booking> list) {
        Map<Long, Barber> barberById = byId(barbers.findAllById(ids(list, Booking::getBarberId)), Barber::getId);
        Map<Long, ServiceOffering> serviceById = byId(services.findAllById(ids(list, Booking::getServiceId)),
                ServiceOffering::getId);
        Map<Long, Shop> shopById = byId(shops.findAllById(
                barberById.values().stream().map(Barber::getShopId).collect(Collectors.toSet())), Shop::getId);

        return list.stream().map(b -> {
            Barber barber = barberById.get(b.getBarberId());
            Shop shop = shopById.get(barber.getShopId());
            return new MyBookingView(b.getId(), b.getStatus(), b.getStartAt(), b.getEndAt(),
                    b.getStatus() == BookingStatus.HELD ? b.getHoldExpiresAt() : null,
                    shop.getId(), shop.getName(), shop.getTimezone().getId(),
                    barber.getId(), barber.getDisplayName(),
                    b.getServiceId(), serviceById.get(b.getServiceId()).getName());
        }).toList();
    }

    private static Set<Long> ids(Collection<Booking> list, Function<Booking, Long> field) {
        return list.stream().map(field).collect(Collectors.toSet());
    }

    private static <T> Map<Long, T> byId(Collection<T> items, Function<T, Long> id) {
        return items.stream().collect(Collectors.toMap(id, Function.identity()));
    }
}
