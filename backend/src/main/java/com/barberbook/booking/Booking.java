package com.barberbook.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * One booking of one barber's time.
 * The generated "slot" range column is not mapped: Postgres computes it from start_at and end_at,
 * and the no_overlap exclusion constraint checks it.
 * Status changes only through the methods below, so the rules live in one place.
 */
@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "barber_id", nullable = false, updatable = false)
    private Long barberId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private Long customerId;

    @Column(name = "service_id", nullable = false, updatable = false)
    private Long serviceId;

    @Column(name = "start_at", nullable = false, updatable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false, updatable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status;

    @Column(name = "hold_expires_at")
    private Instant holdExpiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Optimistic locking: Hibernate adds "AND version = ?" to every UPDATE and bumps it by 1. */
    @Version
    private long version;

    protected Booking() {
    }

    private Booking(long barberId, long customerId, long serviceId,
                    Instant startAt, Instant endAt, Instant holdExpiresAt, Instant createdAt) {
        this.barberId = barberId;
        this.customerId = customerId;
        this.serviceId = serviceId;
        this.startAt = startAt;
        this.endAt = endAt;
        this.status = BookingStatus.HELD;
        this.holdExpiresAt = holdExpiresAt;
        this.createdAt = createdAt;
    }

    /** Creates a new HELD booking that expires {@code holdTtl} after {@code now}. */
    public static Booking hold(long barberId, long customerId, long serviceId,
                               Instant startAt, Instant endAt, Instant now, Duration holdTtl) {
        Objects.requireNonNull(startAt);
        Objects.requireNonNull(endAt);
        Objects.requireNonNull(now);
        Objects.requireNonNull(holdTtl);
        if (!startAt.isBefore(endAt)) {
            throw new IllegalArgumentException("startAt must be before endAt");
        }
        if (holdTtl.isNegative() || holdTtl.isZero()) {
            throw new IllegalArgumentException("holdTtl must be positive");
        }
        return new Booking(barberId, customerId, serviceId, startAt, endAt, now.plus(holdTtl), now);
    }

    /** HELD -> CONFIRMED, only while the hold is still valid. */
    public void confirm(Instant now) {
        requireStatus(BookingStatus.HELD, "confirm");
        if (isHoldExpired(now)) {
            throw new HoldExpiredException("Hold " + id + " expired at " + holdExpiresAt);
        }
        this.status = BookingStatus.CONFIRMED;
    }

    /** CONFIRMED -> CANCELLED. */
    public void cancel() {
        requireStatus(BookingStatus.CONFIRMED, "cancel");
        this.status = BookingStatus.CANCELLED;
    }

    /** HELD -> EXPIRED. Called by the Redis expiry listener and by the sweeper. */
    public void expire() {
        requireStatus(BookingStatus.HELD, "expire");
        this.status = BookingStatus.EXPIRED;
    }

    /** A hold is expired at its expiry instant and after it. */
    public boolean isHoldExpired(Instant now) {
        return status == BookingStatus.HELD && !now.isBefore(holdExpiresAt);
    }

    private void requireStatus(BookingStatus expected, String action) {
        if (status != expected) {
            throw new InvalidBookingStateException(
                    "Cannot " + action + " booking " + id + " in status " + status + " (needs " + expected + ")");
        }
    }

    public Long getId() {
        return id;
    }

    public Long getBarberId() {
        return barberId;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public Long getServiceId() {
        return serviceId;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public Instant getHoldExpiresAt() {
        return holdExpiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
