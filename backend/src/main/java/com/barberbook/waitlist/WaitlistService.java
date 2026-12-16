package com.barberbook.waitlist;

import com.barberbook.common.error.ApiException;
import com.barberbook.common.error.ErrorCode;
import com.barberbook.common.error.NotFoundException;
import com.barberbook.common.error.SqlStates;
import com.barberbook.security.CurrentUser;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.ServiceOffering;
import com.barberbook.shop.ServiceOfferingRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Join, leave and list. Offering freed slots is WaitlistOfferService's job. */
@Service
public class WaitlistService {

    private final WaitlistRepository waitlist;
    private final ServiceOfferingRepository services;
    private final BarberRepository barbers;
    private final ShopRepository shops;
    private final Clock clock;

    public WaitlistService(WaitlistRepository waitlist, ServiceOfferingRepository services,
                           BarberRepository barbers, ShopRepository shops, Clock clock) {
        this.waitlist = waitlist;
        this.services = services;
        this.barbers = barbers;
        this.shops = shops;
        this.clock = clock;
    }

    @Transactional
    public WaitlistEntryView join(CurrentUser caller, JoinWaitlistRequest request) {
        ServiceOffering service = services.findById(request.serviceId())
                .orElseThrow(() -> new NotFoundException("Service", request.serviceId()));
        if (request.barberId() != null) {
            barbers.findById(request.barberId())
                    .filter(Barber::isActive)
                    .filter(b -> b.getShopId().equals(service.getShopId()))
                    .orElseThrow(() -> new NotFoundException("Barber", request.barberId()));
        }
        Shop shop = shops.findById(service.getShopId())
                .orElseThrow(() -> new NotFoundException("Shop", service.getShopId()));
        LocalDate shopToday = LocalDate.now(clock.withZone(shop.getTimezone()));
        if (request.date().isBefore(shopToday)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                    "date must be today or later in the shop's time zone (" + shop.getTimezone().getId() + ").");
        }
        try {
            WaitlistEntry entry = waitlist.saveAndFlush(WaitlistEntry.join(caller.id(), request.barberId(),
                    request.serviceId(), request.date(), clock.instant()));
            return views(List.of(entry)).getFirst();
        } catch (DataIntegrityViolationException e) {
            // Unique index waitlist_one_open_entry_uq: one open entry per customer, barber choice, service, date.
            if (SqlStates.UNIQUE_VIOLATION.equals(SqlStates.of(e))) {
                throw new ApiException(HttpStatus.CONFLICT, ErrorCode.ALREADY_ON_WAITLIST,
                        "You are already on this waitlist.");
            }
            throw e;
        }
    }

    @Transactional
    public WaitlistEntryView leave(CurrentUser caller, long entryId) {
        WaitlistEntry entry = waitlist.findById(entryId)
                .filter(e -> e.getCustomerId() == caller.id())
                .orElseThrow(() -> new NotFoundException("Waitlist entry", entryId));
        entry.leave();
        return views(List.of(entry)).getFirst();
    }

    @Transactional(readOnly = true)
    public List<WaitlistEntryView> mine(CurrentUser caller) {
        return views(waitlist.findByCustomerIdOrderByCreatedAtDesc(caller.id()));
    }

    /** Adds shop, barber and service names. One query per kind for the whole list (no N+1). */
    private List<WaitlistEntryView> views(List<WaitlistEntry> entries) {
        Map<Long, ServiceOffering> serviceById = byId(services.findAllById(
                entries.stream().map(WaitlistEntry::getServiceId).collect(Collectors.toSet())), ServiceOffering::getId);
        Map<Long, Barber> barberById = byId(barbers.findAllById(
                entries.stream().map(WaitlistEntry::getBarberId).filter(Objects::nonNull).collect(Collectors.toSet())),
                Barber::getId);
        Map<Long, Shop> shopById = byId(shops.findAllById(
                serviceById.values().stream().map(ServiceOffering::getShopId).collect(Collectors.toSet())), Shop::getId);
        return entries.stream().map(e -> {
            ServiceOffering service = serviceById.get(e.getServiceId());
            Shop shop = shopById.get(service.getShopId());
            Barber barber = e.getBarberId() == null ? null : barberById.get(e.getBarberId());
            return new WaitlistEntryView(e.getId(), shop.getId(), shop.getName(), e.getBarberId(),
                    barber == null ? null : barber.getDisplayName(), service.getId(), service.getName(),
                    e.getWaitDate(), e.getStatus(), e.getOfferedBookingId(), e.getCreatedAt());
        }).toList();
    }

    private static <T> Map<Long, T> byId(Collection<T> items, Function<T, Long> id) {
        return items.stream().collect(Collectors.toMap(id, Function.identity()));
    }
}
