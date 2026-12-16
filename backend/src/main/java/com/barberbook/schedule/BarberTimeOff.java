package com.barberbook.schedule;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * A one-off absence between two real instants, for example a holiday.
 * The generated "period" range column is not mapped: Postgres computes it from start_at and end_at.
 */
@Entity
@Table(name = "barber_time_off")
public class BarberTimeOff {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "barber_id", nullable = false, updatable = false)
    private Long barberId;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    protected BarberTimeOff() {
    }

    private BarberTimeOff(long barberId, Instant startAt, Instant endAt) {
        this.barberId = barberId;
        change(startAt, endAt);
    }

    public static BarberTimeOff create(long barberId, Instant startAt, Instant endAt) {
        return new BarberTimeOff(barberId, startAt, endAt);
    }

    /** Used by the schedule editor in B8. */
    public void change(Instant startAt, Instant endAt) {
        Objects.requireNonNull(startAt);
        Objects.requireNonNull(endAt);
        if (!startAt.isBefore(endAt)) {
            throw new IllegalArgumentException("startAt must be before endAt");
        }
        this.startAt = startAt;
        this.endAt = endAt;
    }

    public Long getId() {
        return id;
    }

    public Long getBarberId() {
        return barberId;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }
}
