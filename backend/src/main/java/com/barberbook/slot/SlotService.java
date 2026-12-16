package com.barberbook.slot;

import com.barberbook.booking.BookingRepository;
import com.barberbook.common.error.ApiException;
import com.barberbook.common.error.ErrorCode;
import com.barberbook.common.error.NotFoundException;
import com.barberbook.config.BarberBookProperties;
import com.barberbook.schedule.BarberBreakRepository;
import com.barberbook.schedule.BarberShiftRepository;
import com.barberbook.schedule.BarberTimeOffRepository;
import com.barberbook.schedule.WeeklyTimeBlock;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.ServiceOffering;
import com.barberbook.shop.ServiceOfferingRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads one barber's day from the database and hands it to the pure SlotCalculator.
 * I/O here, maths there.
 */
@Service
@Transactional(readOnly = true)
public class SlotService {

    private final BarberRepository barbers;
    private final ServiceOfferingRepository services;
    private final ShopRepository shops;
    private final BarberShiftRepository shifts;
    private final BarberBreakRepository breaks;
    private final BarberTimeOffRepository timeOff;
    private final BookingRepository bookings;
    private final Clock clock;
    private final Duration step;

    public SlotService(BarberRepository barbers, ServiceOfferingRepository services, ShopRepository shops,
                       BarberShiftRepository shifts, BarberBreakRepository breaks,
                       BarberTimeOffRepository timeOff, BookingRepository bookings,
                       Clock clock, BarberBookProperties properties) {
        this.barbers = barbers;
        this.services = services;
        this.shops = shops;
        this.shifts = shifts;
        this.breaks = breaks;
        this.timeOff = timeOff;
        this.bookings = bookings;
        this.clock = clock;
        this.step = properties.slots().step();
    }

    /** Free slots for display: schedule AND existing bookings are taken into account. */
    public SlotsResponse findSlots(long barberId, long serviceId, LocalDate date) {
        Context context = load(barberId, serviceId);
        Duration duration = context.service().duration();
        List<SlotView> slots = starts(context, date, true).stream()
                .map(start -> new SlotView(start, start.plus(duration)))
                .toList();
        return new SlotsResponse(barberId, serviceId, date, context.zone().getId(),
                context.service().getDurationMinutes(), slots);
    }

    /**
     * For holds: is {@code start} a valid start in the barber's SCHEDULE (shift, breaks, time off, grid, not past)?
     * Existing bookings are deliberately ignored here. Whether the time is still free is decided by the
     * database's no_overlap constraint at insert time, because a check here would race.
     */
    public BookableTime requireBookableStart(long barberId, long serviceId, Instant start) {
        Context context = load(barberId, serviceId);
        LocalDate date = LocalDate.ofInstant(start, context.zone());
        if (!starts(context, date, false).contains(start)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.SLOT_UNAVAILABLE,
                    "That start time is not bookable for this barber and service.");
        }
        return new BookableTime(barberId, serviceId, start, start.plus(context.service().duration()));
    }

    // ----- internals -----

    private record Context(Barber barber, ServiceOffering service, ZoneId zone) {
    }

    private Context load(long barberId, long serviceId) {
        Barber barber = barbers.findById(barberId)
                .filter(Barber::isActive)
                .orElseThrow(() -> new NotFoundException("Barber", barberId));
        // The service must be offered by the barber's own shop.
        ServiceOffering service = services.findById(serviceId)
                .filter(s -> s.getShopId().equals(barber.getShopId()))
                .orElseThrow(() -> new NotFoundException("Service", serviceId));
        Shop shop = shops.findById(barber.getShopId())
                .orElseThrow(() -> new NotFoundException("Shop", barber.getShopId()));
        return new Context(barber, service, shop.getTimezone());
    }

    private List<Instant> starts(Context context, LocalDate date, boolean includeBookings) {
        long barberId = context.barber().getId();
        ZoneId zone = context.zone();

        // The shop-local day as real instants: [local midnight, next local midnight).
        Instant dayStart = date.atStartOfDay(zone).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant();

        List<LocalTimeWindow> dayShifts = shifts
                .findByBarberIdAndDayOfWeekOrderByStartTimeAsc(barberId, date.getDayOfWeek())
                .stream().map(SlotService::toWindow).toList();
        List<LocalTimeWindow> dayBreaks = breaks
                .findByBarberIdAndDayOfWeekOrderByStartTimeAsc(barberId, date.getDayOfWeek())
                .stream().map(SlotService::toWindow).toList();

        List<TimeInterval> busy = new ArrayList<>();
        timeOff.findOverlapping(barberId, dayStart, dayEnd)
                .forEach(t -> busy.add(new TimeInterval(t.getStartAt(), t.getEndAt())));
        if (includeBookings) {
            bookings.findActiveOverlapping(barberId, dayStart, dayEnd)
                    .forEach(b -> busy.add(new TimeInterval(b.getStartAt(), b.getEndAt())));
        }

        return SlotCalculator.availableStarts(new SlotRequest(zone, date, dayShifts, dayBreaks, busy,
                context.service().duration(), step, clock.instant()));
    }

    private static LocalTimeWindow toWindow(WeeklyTimeBlock block) {
        return new LocalTimeWindow(block.getStartTime(), block.getEndTime());
    }
}
