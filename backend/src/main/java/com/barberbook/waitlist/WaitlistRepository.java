package com.barberbook.waitlist;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WaitlistRepository extends JpaRepository<WaitlistEntry, Long> {

    /**
     * The oldest WAITING entry that can use a freed slot, locked for this transaction.
     * <ul>
     *   <li>same shop-local date</li>
     *   <li>asked for this barber, or for any barber in this barber's shop</li>
     *   <li>their service takes no longer than the freed time</li>
     *   <li>not the customer who just gave the slot up</li>
     * </ul>
     * FOR UPDATE SKIP LOCKED: lock the row we pick; if another transaction already locked a candidate,
     * skip it instead of waiting, so two offer processes never offer to the same person.
     */
    @Query(value = """
            SELECT w.* FROM waitlist_entries w
            JOIN services s ON s.id = w.service_id
            WHERE w.status = 'WAITING'
              AND w.wait_date = :date
              AND s.shop_id = :shopId
              AND (w.barber_id = :barberId OR w.barber_id IS NULL)
              AND s.duration_minutes <= :gapMinutes
              AND w.customer_id <> :excludeCustomerId
            ORDER BY w.created_at, w.id
            LIMIT 1
            FOR UPDATE OF w SKIP LOCKED
            """, nativeQuery = true)
    Optional<WaitlistEntry> lockNextCandidate(@Param("date") LocalDate date,
                                              @Param("shopId") long shopId,
                                              @Param("barberId") long barberId,
                                              @Param("gapMinutes") long gapMinutes,
                                              @Param("excludeCustomerId") long excludeCustomerId);

    Optional<WaitlistEntry> findByOfferedBookingIdAndStatus(long bookingId, WaitlistStatus status);

    List<WaitlistEntry> findByCustomerIdOrderByCreatedAtDesc(long customerId);
}
