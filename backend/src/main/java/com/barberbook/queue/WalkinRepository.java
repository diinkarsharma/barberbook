package com.barberbook.queue;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WalkinRepository extends JpaRepository<WalkinEntry, Long> {

    List<WalkinEntry> findByShopIdAndStatusInOrderByPositionAsc(long shopId, Collection<QueueStatus> statuses);

    Optional<WalkinEntry> findByIdAndShopId(long id, long shopId);

    boolean existsByShopIdAndCustomerIdAndStatusIn(long shopId, long customerId, Collection<QueueStatus> statuses);

    boolean existsByBarberIdAndStatus(long barberId, QueueStatus status);

    /** Highest ticket number so far in this shop (0 if none). Only call while holding the shop lock. */
    @Query("select coalesce(max(w.position), 0) from WalkinEntry w where w.shopId = :shopId")
    int maxTicket(@Param("shopId") long shopId);
}
