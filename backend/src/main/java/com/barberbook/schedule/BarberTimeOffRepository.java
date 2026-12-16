package com.barberbook.schedule;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BarberTimeOffRepository extends JpaRepository<BarberTimeOff, Long> {

    /**
     * Time off that overlaps [from, to). Native SQL because JPQL has no range type or && operator;
     * this form can use the GiST index on (barber_id, period).
     */
    @Query(value = """
            SELECT * FROM barber_time_off
            WHERE barber_id = :barberId
              AND period && tstzrange(CAST(:from AS timestamptz), CAST(:to AS timestamptz), '[)')
            ORDER BY start_at
            """, nativeQuery = true)
    List<BarberTimeOff> findOverlapping(@Param("barberId") long barberId,
                                        @Param("from") Instant from,
                                        @Param("to") Instant to);

    List<BarberTimeOff> findByBarberIdOrderByStartAtAsc(long barberId);
}
