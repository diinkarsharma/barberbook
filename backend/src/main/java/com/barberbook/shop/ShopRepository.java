package com.barberbook.shop;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShopRepository extends JpaRepository<Shop, Long> {

    List<Shop> findAllByOrderByNameAsc();

    /** Used by the dev seeder to find a demo shop it created earlier. */
    Optional<Shop> findFirstByNameOrderByIdAsc(String name);

    List<Shop> findByOwnerIdOrderByNameAsc(long ownerId);

    /**
     * SELECT ... FOR UPDATE on the shop row. Every walk-in queue change for a shop takes this lock first,
     * so changes to one shop's queue happen one at a time (ticket numbers, who's in which chair).
     * Other shops are never affected.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shop s where s.id = :id")
    Optional<Shop> lockById(@Param("id") long id);
}
