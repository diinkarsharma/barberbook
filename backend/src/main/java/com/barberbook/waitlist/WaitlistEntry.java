package com.barberbook.waitlist;

import com.barberbook.common.error.ApiException;
import com.barberbook.common.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.http.HttpStatus;

/** One customer waiting for a freed slot. barberId null = any barber in the service's shop. */
@Entity
@Table(name = "waitlist_entries")
public class WaitlistEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private Long customerId;

    @Column(name = "barber_id", updatable = false)
    private Long barberId;

    @Column(name = "service_id", nullable = false, updatable = false)
    private Long serviceId;

    @Column(name = "wait_date", nullable = false, updatable = false)
    private LocalDate waitDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WaitlistStatus status;

    @Column(name = "offered_booking_id")
    private Long offeredBookingId;

    protected WaitlistEntry() {
    }

    private WaitlistEntry(long customerId, Long barberId, long serviceId, LocalDate waitDate, Instant createdAt) {
        this.customerId = customerId;
        this.barberId = barberId;
        this.serviceId = serviceId;
        this.waitDate = Objects.requireNonNull(waitDate);
        this.createdAt = Objects.requireNonNull(createdAt);
        this.status = WaitlistStatus.WAITING;
    }

    public static WaitlistEntry join(long customerId, Long barberId, long serviceId, LocalDate date, Instant now) {
        return new WaitlistEntry(customerId, barberId, serviceId, date, now);
    }

    /** WAITING -> OFFERED: a HELD booking was created for this customer. */
    void offer(long bookingId) {
        requireStatus(WaitlistStatus.WAITING);
        this.status = WaitlistStatus.OFFERED;
        this.offeredBookingId = bookingId;
    }

    /** OFFERED -> BOOKED: the customer confirmed the offered hold. */
    void markBooked() {
        requireStatus(WaitlistStatus.OFFERED);
        this.status = WaitlistStatus.BOOKED;
    }

    /** OFFERED -> CANCELLED: the offer expired unconfirmed; the next person gets a chance. */
    void offerLapsed() {
        requireStatus(WaitlistStatus.OFFERED);
        this.status = WaitlistStatus.CANCELLED;
    }

    /** The customer leaves. Only while WAITING: a pending offer must be confirmed or left to expire. */
    void leave() {
        if (status == WaitlistStatus.OFFERED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.WAITLIST_OFFER_PENDING,
                    "You have a slot on offer. Confirm it or let it expire.");
        }
        if (status != WaitlistStatus.WAITING) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.BOOKING_STATE_CONFLICT,
                    "This waitlist entry is already " + status + ".");
        }
        this.status = WaitlistStatus.CANCELLED;
    }

    private void requireStatus(WaitlistStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Waitlist entry " + id + " is " + status + ", expected " + expected);
        }
    }

    public Long getId() {
        return id;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public Long getBarberId() {
        return barberId;
    }

    public Long getServiceId() {
        return serviceId;
    }

    public LocalDate getWaitDate() {
        return waitDate;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public WaitlistStatus getStatus() {
        return status;
    }

    public Long getOfferedBookingId() {
        return offeredBookingId;
    }
}
