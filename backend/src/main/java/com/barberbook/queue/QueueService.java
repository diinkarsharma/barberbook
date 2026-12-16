package com.barberbook.queue;

import com.barberbook.common.error.ApiException;
import com.barberbook.common.error.ErrorCode;
import com.barberbook.common.error.NotFoundException;
import com.barberbook.schedule.BarberBreakRepository;
import com.barberbook.schedule.BarberShiftRepository;
import com.barberbook.schedule.WeeklyTimeBlock;
import com.barberbook.security.CurrentUser;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.ServiceOffering;
import com.barberbook.shop.ServiceOfferingRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import com.barberbook.user.Role;
import com.barberbook.user.UserAccountRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The walk-in queue. Every change locks the shop row first (SELECT ... FOR UPDATE), so one shop's queue changes
 * one at a time: ticket numbers never repeat and a barber can't be given two people at once.
 * After each change commits, QueueBroadcaster pushes the whole queue to /topic/shops/{id}/queue.
 */
@Service
public class QueueService {

    private static final Set<QueueStatus> ACTIVE = EnumSet.of(QueueStatus.WAITING, QueueStatus.IN_CHAIR);

    private final WalkinRepository queue;
    private final ShopRepository shops;
    private final BarberRepository barbers;
    private final ServiceOfferingRepository services;
    private final UserAccountRepository users;
    private final BarberShiftRepository shifts;
    private final BarberBreakRepository breaks;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public QueueService(WalkinRepository queue, ShopRepository shops, BarberRepository barbers,
                        ServiceOfferingRepository services, UserAccountRepository users,
                        BarberShiftRepository shifts, BarberBreakRepository breaks,
                        ApplicationEventPublisher events, Clock clock) {
        this.queue = queue;
        this.shops = shops;
        this.barbers = barbers;
        this.services = services;
        this.users = users;
        this.shifts = shifts;
        this.breaks = breaks;
        this.events = events;
        this.clock = clock;
    }

    // ----- changes -----

    @Transactional
    public JoinQueueResponse join(CurrentUser caller, long shopId, JoinQueueRequest request) {
        Shop shop = shops.lockById(shopId).orElseThrow(() -> new NotFoundException("Shop", shopId));
        ServiceOffering service = services.findById(request.serviceId())
                .filter(s -> s.getShopId().equals(shop.getId()))
                .orElseThrow(() -> new NotFoundException("Service", request.serviceId()));
        // Safe as a plain check: we hold the shop lock, so nobody else is changing this queue right now.
        // The unique index walkin_one_active_entry_per_customer_uq is the safety net.
        if (queue.existsByShopIdAndCustomerIdAndStatusIn(shopId, caller.id(), ACTIVE)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.ALREADY_IN_QUEUE, "You are already in this queue.");
        }
        String name = users.findById(caller.id()).orElseThrow(() -> new NotFoundException("User", caller.id())).getName();
        int ticket = queue.maxTicket(shopId) + 1;
        WalkinEntry entry = queue.saveAndFlush(WalkinEntry.join(shopId, caller.id(), name, service.getId(), ticket,
                clock.instant()));
        events.publishEvent(new QueueChanged(shopId));
        return new JoinQueueResponse(entry.getId(), entry.getPosition(), view(shop));
    }

    /** Barbers of this shop and its owner move people along: IN_CHAIR, DONE or LEFT. */
    @Transactional
    public QueueView updateStatus(CurrentUser caller, long shopId, long entryId, UpdateQueueStatusRequest request) {
        Shop shop = shops.lockById(shopId).orElseThrow(() -> new NotFoundException("Shop", shopId));
        Barber callerBarber = requireShopStaff(caller, shop);
        WalkinEntry entry = queue.findByIdAndShopId(entryId, shopId)
                .orElseThrow(() -> new NotFoundException("Queue entry", entryId));

        switch (request.status()) {
            case IN_CHAIR -> {
                Barber barber = callerBarber != null ? callerBarber : requireBarberOfShop(request.barberId(), shop);
                if (queue.existsByBarberIdAndStatus(barber.getId(), QueueStatus.IN_CHAIR)) {
                    throw new ApiException(HttpStatus.CONFLICT, ErrorCode.BARBER_BUSY,
                            barber.getDisplayName() + " already has someone in the chair. Mark them DONE first.");
                }
                entry.seat(barber.getId(), clock.instant());
            }
            case DONE -> entry.finish();
            case LEFT -> entry.markLeft();
            case WAITING -> throw new IllegalArgumentException("rejected by validation");
        }
        queue.flush();
        events.publishEvent(new QueueChanged(shopId));
        return view(shop);
    }

    // ----- reads -----

    @Transactional(readOnly = true)
    public QueueView view(long shopId) {
        return view(shops.findById(shopId).orElseThrow(() -> new NotFoundException("Shop", shopId)));
    }

    private QueueView view(Shop shop) {
        Instant now = clock.instant();
        List<WalkinEntry> active = queue.findByShopIdAndStatusInOrderByPositionAsc(shop.getId(), ACTIVE);
        Map<Long, ServiceOffering> serviceById = services.findAllById(
                        active.stream().map(WalkinEntry::getServiceId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(ServiceOffering::getId, Function.identity()));
        List<Barber> shopBarbers = barbers.findByShopIdAndActiveTrueOrderByDisplayNameAsc(shop.getId());
        Map<Long, String> barberName = shopBarbers.stream()
                .collect(Collectors.toMap(Barber::getId, Barber::getDisplayName));

        // When is each on-shift barber free? Now, or when their current customer's service should end.
        Map<Long, Instant> freeAt = new HashMap<>();
        for (Barber barber : onShiftNow(shopBarbers, shop, now)) {
            freeAt.put(barber.getId(), now);
        }
        for (WalkinEntry e : active) {
            if (e.getStatus() == QueueStatus.IN_CHAIR && freeAt.containsKey(e.getBarberId())) {
                Instant ends = e.getStartedAt().plus(serviceById.get(e.getServiceId()).duration());
                freeAt.put(e.getBarberId(), ends.isAfter(now) ? ends : now);
            }
        }

        List<WalkinEntry> waiting = active.stream().filter(e -> e.getStatus() == QueueStatus.WAITING).toList();
        List<Long> waits = WaitEstimator.estimateMinutes(now, new ArrayList<>(freeAt.values()),
                waiting.stream().map(e -> serviceById.get(e.getServiceId()).duration()).toList());
        Map<Long, Long> waitByEntry = new HashMap<>();
        for (int i = 0; i < waiting.size(); i++) {
            waitByEntry.put(waiting.get(i).getId(), waits.get(i));
        }

        List<QueueView.Entry> entries = active.stream().map(e -> {
            ServiceOffering service = serviceById.get(e.getServiceId());
            return new QueueView.Entry(e.getId(), e.getPosition(), shortName(e.getCustomerName()), service.getName(),
                    service.getDurationMinutes(), e.getStatus(),
                    e.getBarberId() == null ? null : barberName.get(e.getBarberId()),
                    waitByEntry.get(e.getId()));
        }).toList();
        return new QueueView(shop.getId(), freeAt.size(), now, entries);
    }

    /** Active barbers whose shift covers this moment (shop-local time) and who aren't on a break. */
    private List<Barber> onShiftNow(List<Barber> candidates, Shop shop, Instant now) {
        ZonedDateTime local = now.atZone(shop.getTimezone());
        LocalTime time = local.toLocalTime();
        return candidates.stream()
                .filter(b -> covers(shifts.findByBarberIdAndDayOfWeekOrderByStartTimeAsc(b.getId(), local.getDayOfWeek()), time))
                .filter(b -> !covers(breaks.findByBarberIdAndDayOfWeekOrderByStartTimeAsc(b.getId(), local.getDayOfWeek()), time))
                .toList();
    }

    private static boolean covers(List<? extends WeeklyTimeBlock> blocks, LocalTime time) {
        return blocks.stream().anyMatch(b -> !time.isBefore(b.getStartTime()) && time.isBefore(b.getEndTime()));
    }

    /** "Ravi Kumar Singh" -> "Ravi S."; "Ravi" -> "Ravi". Everyone watching the queue sees this. */
    static String shortName(String fullName) {
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0];
        }
        return parts[0] + " " + Character.toUpperCase(parts[parts.length - 1].charAt(0)) + ".";
    }

    // ----- who may change the queue -----

    /**
     * Returns the caller's own barber record if they are a barber of this shop, null if they are its owner.
     * Anyone else: 403. Both sides come from trusted sources: the token's user id, and the database rows.
     */
    private Barber requireShopStaff(CurrentUser caller, Shop shop) {
        if (caller.role() == Role.OWNER && shop.getOwnerId() == caller.id()) {
            return null;
        }
        if (caller.role() == Role.BARBER) {
            Barber own = barbers.findByUserId(caller.id()).orElse(null);
            if (own != null && own.isActive() && own.getShopId().equals(shop.getId())) {
                return own;
            }
        }
        throw new AccessDeniedException("User " + caller.id() + " is not staff of shop " + shop.getId());
    }

    private Barber requireBarberOfShop(Long barberId, Shop shop) {
        if (barberId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                    "barberId is required when the owner seats a customer.");
        }
        return barbers.findById(barberId)
                .filter(Barber::isActive)
                .filter(b -> b.getShopId().equals(shop.getId()))
                .orElseThrow(() -> new NotFoundException("Barber", barberId));
    }
}
