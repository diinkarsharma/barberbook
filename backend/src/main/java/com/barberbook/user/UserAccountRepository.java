package com.barberbook.user;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Callers pass an email already normalised with {@link UserAccount#normalizeEmail(String)}. */
public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    Optional<UserAccount> findByEmail(String email);

    boolean existsByEmail(String email);

    /**
     * SELECT ... FOR UPDATE: locks this user's row until the transaction ends.
     * A second transaction asking for the same lock waits. Used to make "count my holds, then add one"
     * safe for a single customer sending several requests at once (pessimistic locking).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserAccount u where u.id = :id")
    Optional<UserAccount> lockById(@Param("id") long id);
}
