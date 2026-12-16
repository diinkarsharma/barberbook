package com.barberbook.shop;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BarberRepository extends JpaRepository<Barber, Long> {

    List<Barber> findByShopIdAndActiveTrueOrderByDisplayNameAsc(long shopId);

    /** Active barbers of many shops in one query (the shop list cards). */
    List<Barber> findByShopIdInAndActiveTrue(Collection<Long> shopIds);

    Optional<Barber> findByUserId(long userId);
}
