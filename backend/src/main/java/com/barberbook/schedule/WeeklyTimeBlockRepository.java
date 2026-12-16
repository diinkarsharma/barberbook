package com.barberbook.schedule;

import java.time.DayOfWeek;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.NoRepositoryBean;

/**
 * Shared queries for shifts and breaks, so the schedule service can treat both the same way.
 * {@code @NoRepositoryBean}: Spring must not try to create a repository for this generic parent itself,
 * only for the concrete children (BarberShiftRepository, BarberBreakRepository).
 */
@NoRepositoryBean
public interface WeeklyTimeBlockRepository<T extends WeeklyTimeBlock> extends JpaRepository<T, Long> {

    List<T> findByBarberIdAndDayOfWeekOrderByStartTimeAsc(long barberId, DayOfWeek dayOfWeek);

    List<T> findByBarberIdOrderByDayOfWeekAscStartTimeAsc(long barberId);

    /** One day's blocks for many barbers in one query (the shop list cards). */
    List<T> findByBarberIdInAndDayOfWeek(Collection<Long> barberIds, DayOfWeek dayOfWeek);
}
