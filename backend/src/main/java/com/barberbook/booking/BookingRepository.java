package com.barberbook.booking;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    /**
     * HELD or CONFIRMED bookings of one barber that overlap [from, to), sorted by start.
     * Native SQL so Postgres can use the GiST index behind the no_overlap constraint:
     * the WHERE clause matches that index's own condition (status IN ('HELD','CONFIRMED')).
     */
    @Query(value = """
            SELECT * FROM bookings
            WHERE barber_id = :barberId
              AND status IN ('HELD', 'CONFIRMED')
              AND slot && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            ORDER BY start_at
            """, nativeQuery = true)
    List<Booking> findActiveOverlapping(@Param("barberId") long barberId,
                                        @Param("from") Instant from,
                                        @Param("to") Instant to);

    /** Holds that still count against the per-customer cap: HELD and not yet past their expiry. */
    long countByCustomerIdAndStatusAndHoldExpiresAtAfter(long customerId, BookingStatus status, Instant now);

    /** "My bookings": newest appointment first, capped at 100 (paging is a documented next step). */
    List<Booking> findTop100ByCustomerIdOrderByStartAtDesc(long customerId);

    /**
     * Ids of HELD bookings whose hold has run out, oldest first, at most {@code limit}.
     * Uses the small partial index bookings_held_expiry_idx (hold_expires_at WHERE status = 'HELD').
     */
    @Query("select b.id from Booking b where b.status = com.barberbook.booking.BookingStatus.HELD "
            + "and b.holdExpiresAt <= :now order by b.holdExpiresAt")
    List<Long> findDueHoldIds(@Param("now") Instant now, Limit limit);
}
