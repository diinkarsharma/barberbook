package com.barberbook.queue;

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
import java.util.Objects;
import org.springframework.http.HttpStatus;

/** One person in a shop's walk-in queue. "position" is their ticket number, increasing per shop. */
@Entity
@Table(name = "walkin_queue")
public class WalkinEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shop_id", nullable = false, updatable = false)
    private Long shopId;

    @Column(name = "customer_id", updatable = false)
    private Long customerId;

    @Column(name = "customer_name", nullable = false, updatable = false)
    private String customerName;

    @Column(name = "service_id", nullable = false, updatable = false)
    private Long serviceId;

    @Column(nullable = false, updatable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private QueueStatus status;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    @Column(name = "barber_id")
    private Long barberId;

    @Column(name = "started_at")
    private Instant startedAt;

    protected WalkinEntry() {
    }

    private WalkinEntry(long shopId, long customerId, String customerName, long serviceId, int position, Instant now) {
        this.shopId = shopId;
        this.customerId = customerId;
        this.customerName = Objects.requireNonNull(customerName);
        this.serviceId = serviceId;
        this.position = position;
        this.status = QueueStatus.WAITING;
        this.joinedAt = Objects.requireNonNull(now);
    }

    static WalkinEntry join(long shopId, long customerId, String customerName, long serviceId, int ticket, Instant now) {
        return new WalkinEntry(shopId, customerId, customerName, serviceId, ticket, now);
    }

    /** WAITING -> IN_CHAIR with this barber, starting now. */
    void seat(long barberId, Instant now) {
        require(QueueStatus.WAITING, QueueStatus.IN_CHAIR);
        this.status = QueueStatus.IN_CHAIR;
        this.barberId = barberId;
        this.startedAt = now;
    }

    /** IN_CHAIR -> DONE. */
    void finish() {
        require(QueueStatus.IN_CHAIR, QueueStatus.DONE);
        this.status = QueueStatus.DONE;
    }

    /** WAITING -> LEFT: walked out or didn't answer when called. */
    void markLeft() {
        require(QueueStatus.WAITING, QueueStatus.LEFT);
        this.status = QueueStatus.LEFT;
    }

    private void require(QueueStatus expected, QueueStatus target) {
        if (status != expected) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.QUEUE_STATE_CONFLICT,
                    "Ticket " + position + " is " + status + "; it can't become " + target + ".");
        }
    }

    public Long getId() {
        return id;
    }

    public Long getShopId() {
        return shopId;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public Long getServiceId() {
        return serviceId;
    }

    public int getPosition() {
        return position;
    }

    public QueueStatus getStatus() {
        return status;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    public Long getBarberId() {
        return barberId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }
}
