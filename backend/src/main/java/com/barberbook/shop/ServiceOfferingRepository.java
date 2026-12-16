package com.barberbook.shop;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ServiceOfferingRepository extends JpaRepository<ServiceOffering, Long> {

    List<ServiceOffering> findByShopIdOrderByNameAsc(long shopId);

    /** Services of many shops in one query (the shop list cards). */
    List<ServiceOffering> findByShopIdIn(Collection<Long> shopIds);
}
