package com.barberbook.shop;

import com.barberbook.common.error.NotFoundException;
import com.barberbook.schedule.BarberBreakRepository;
import com.barberbook.schedule.BarberShiftRepository;
import com.barberbook.schedule.WeeklyTimeBlock;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only use cases for browsing shops. readOnly = true tells Hibernate it can skip dirty checking
 * and tells the database driver no writes are expected.
 */
@Service
@Transactional(readOnly = true)
public class ShopQueryService {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final ShopRepository shops;
    private final BarberRepository barbers;
    private final ServiceOfferingRepository services;
    private final BarberShiftRepository shifts;
    private final BarberBreakRepository breaks;
    private final Clock clock;

    public ShopQueryService(ShopRepository shops, BarberRepository barbers, ServiceOfferingRepository services,
                            BarberShiftRepository shifts, BarberBreakRepository breaks, Clock clock) {
        this.shops = shops;
        this.barbers = barbers;
        this.services = services;
        this.shifts = shifts;
        this.breaks = breaks;
        this.clock = clock;
    }

    public List<ShopSummary> listShops() {
        return summarise(shops.findAllByOrderByNameAsc());
    }

    public ShopSummary getShop(long shopId) {
        return summarise(List.of(requireShop(shopId))).getFirst();
    }

    /** Only active barbers: a barber who left the shop can't be booked. */
    public List<BarberView> listBarbers(long shopId) {
        requireShop(shopId);
        return barbers.findByShopIdAndActiveTrueOrderByDisplayNameAsc(shopId).stream().map(BarberView::of).toList();
    }

    public List<ServiceView> listServices(long shopId) {
        requireShop(shopId);
        return services.findByShopIdOrderByNameAsc(shopId).stream().map(ServiceView::of).toList();
    }

    /**
     * Card facts for many shops with a fixed number of queries (barbers, services, then shifts and breaks once per
     * distinct "today" among the shops' time zones), instead of a few queries per shop (N+1).
     */
    private List<ShopSummary> summarise(List<Shop> shopList) {
        if (shopList.isEmpty()) {
            return List.of();
        }
        List<Long> shopIds = shopList.stream().map(Shop::getId).toList();
        Map<Long, List<Barber>> barbersByShop = barbers.findByShopIdInAndActiveTrue(shopIds).stream()
                .collect(Collectors.groupingBy(Barber::getShopId));
        Map<Long, List<ServiceOffering>> servicesByShop = services.findByShopIdIn(shopIds).stream()
                .collect(Collectors.groupingBy(ServiceOffering::getShopId));

        // Shop-local "now" for each shop. Usually every shop is in Asia/Kolkata, so this is one day.
        Instant nowInstant = clock.instant();
        Map<Long, ZonedDateTime> localNow = shopList.stream()
                .collect(Collectors.toMap(Shop::getId, s -> nowInstant.atZone(s.getTimezone())));
        Map<DayOfWeek, List<Long>> barberIdsByDay = shopList.stream()
                .collect(Collectors.groupingBy(s -> localNow.get(s.getId()).getDayOfWeek(),
                        Collectors.flatMapping(s -> barbersByShop.getOrDefault(s.getId(), List.of()).stream()
                                .map(Barber::getId), Collectors.toList())));
        Map<Long, List<WeeklyTimeBlock>> shiftsToday = new HashMap<>();
        Map<Long, List<WeeklyTimeBlock>> breaksToday = new HashMap<>();
        barberIdsByDay.forEach((day, barberIds) -> {
            if (!barberIds.isEmpty()) {
                groupInto(shiftsToday, shifts.findByBarberIdInAndDayOfWeek(barberIds, day));
                groupInto(breaksToday, breaks.findByBarberIdInAndDayOfWeek(barberIds, day));
            }
        });

        List<ShopSummary> result = new ArrayList<>(shopList.size());
        for (Shop shop : shopList) {
            List<Barber> shopBarbers = barbersByShop.getOrDefault(shop.getId(), List.of());
            List<ServiceOffering> shopServices = servicesByShop.getOrDefault(shop.getId(), List.of());
            LocalTime time = localNow.get(shop.getId()).toLocalTime();

            int onShift = 0;
            LocalTime opens = null;
            LocalTime closes = null;
            for (Barber barber : shopBarbers) {
                List<WeeklyTimeBlock> todays = shiftsToday.getOrDefault(barber.getId(), List.of());
                if (covers(todays, time) && !covers(breaksToday.getOrDefault(barber.getId(), List.of()), time)) {
                    onShift++;
                }
                for (WeeklyTimeBlock shift : todays) {
                    opens = opens == null || shift.getStartTime().isBefore(opens) ? shift.getStartTime() : opens;
                    closes = closes == null || shift.getEndTime().isAfter(closes) ? shift.getEndTime() : closes;
                }
            }
            Integer priceFrom = shopServices.stream().map(ServiceOffering::priceRupees).filter(Objects::nonNull)
                    .min(Integer::compare).orElse(null);
            ShopView view = ShopView.of(shop);
            result.add(new ShopSummary(view.id(), view.name(), view.timezone(), view.city(), view.area(),
                    view.address(), view.tagline(), shopBarbers.size(), shopServices.size(), priceFrom, onShift,
                    format(opens), format(closes)));
        }
        return result;
    }

    private static void groupInto(Map<Long, List<WeeklyTimeBlock>> target, Collection<? extends WeeklyTimeBlock> blocks) {
        blocks.forEach(b -> target.computeIfAbsent(b.getBarberId(), id -> new ArrayList<>()).add(b));
    }

    /** Same rule as the slot engine and the walk-in queue: start included, end excluded. */
    private static boolean covers(List<WeeklyTimeBlock> blocks, LocalTime time) {
        return blocks.stream().anyMatch(b -> !time.isBefore(b.getStartTime()) && time.isBefore(b.getEndTime()));
    }

    private static String format(LocalTime time) {
        return time == null ? null : time.format(HH_MM);
    }

    /** An unknown shop is a 404, not an empty list, so a typo in the URL doesn't look like "no barbers". */
    private Shop requireShop(long shopId) {
        return shops.findById(shopId).orElseThrow(() -> new NotFoundException("Shop", shopId));
    }
}
