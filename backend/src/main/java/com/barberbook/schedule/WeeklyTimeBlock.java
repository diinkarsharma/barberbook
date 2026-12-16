package com.barberbook.schedule;

import com.barberbook.common.jpa.DayOfWeekConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Objects;

/**
 * Shared columns of shifts and breaks: a repeating weekly block in shop-local wall-clock time,
 * such as "every Monday 09:00-18:00". Not a table itself; each subclass has its own table.
 */
@MappedSuperclass
public abstract class WeeklyTimeBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "barber_id", nullable = false, updatable = false)
    private Long barberId;

    @Convert(converter = DayOfWeekConverter.class)
    @Column(name = "day_of_week", nullable = false)
    private DayOfWeek dayOfWeek;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    protected WeeklyTimeBlock() {
    }

    protected WeeklyTimeBlock(long barberId, DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
        this.barberId = barberId;
        change(dayOfWeek, startTime, endTime);
    }

    /** Used by the schedule editor in B8. */
    public void change(DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
        Objects.requireNonNull(dayOfWeek);
        Objects.requireNonNull(startTime);
        Objects.requireNonNull(endTime);
        if (!startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("startTime must be before endTime (blocks cannot cross midnight)");
        }
        this.dayOfWeek = dayOfWeek;
        this.startTime = startTime;
        this.endTime = endTime;
    }

    public Long getId() {
        return id;
    }

    public Long getBarberId() {
        return barberId;
    }

    public DayOfWeek getDayOfWeek() {
        return dayOfWeek;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }
}
