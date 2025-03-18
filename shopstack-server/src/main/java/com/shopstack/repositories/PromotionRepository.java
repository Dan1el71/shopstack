package com.shopstack.repositories;

import com.shopstack.model.Promotion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Promotions (coupon codes) and their configuration.
 */
@Repository
public interface PromotionRepository extends JpaRepository<Promotion, Long> {

    /**
     * Looks up a code without locking, used for read-only quotes.
     *
     * @param code normalized upper-case code.
     * @return the promotion, if any.
     */
    Optional<Promotion> findByCode(String code);

    /**
     * Locks the promotion row for the duration of checkout. Serializing
     * redemptions per code makes the usage limits safe under concurrency.
     *
     * @param code normalized upper-case code.
     * @return the locked promotion, if any.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM promotions p WHERE p.code = :code")
    Optional<Promotion> findByCodeForUpdate(@Param("code") String code);
}
