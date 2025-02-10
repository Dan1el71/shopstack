package com.shopstack.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, String> {

    /**
     * Atomically claims a batch of pending events for one publisher. The single
     * UPDATE is the compare-and-set: concurrent publishers see different rows and
     * never publish the same event twice. Claims older than {@code staleBefore}
     * are considered abandoned and may be reclaimed.
     *
     * @param now         current time.
     * @param staleBefore cutoff for abandoned claims.
     * @param owner       unique publisher id.
     * @param batchSize   maximum rows to claim.
     * @return number of claimed rows.
     */
    @Modifying
    @Query(value = """
            UPDATE outbox_events
               SET claimed_at = :now, claimed_by = :owner
             WHERE published_at IS NULL
               AND next_attempt_at <= :now
               AND (claimed_at IS NULL OR claimed_at < :staleBefore)
             ORDER BY created_at
             LIMIT :batchSize
            """, nativeQuery = true)
    int claimPending(@Param("now") LocalDateTime now,
                     @Param("staleBefore") LocalDateTime staleBefore,
                     @Param("owner") String owner,
                     @Param("batchSize") int batchSize);

    /**
     * Returns the rows claimed by one publisher.
     *
     * @param claimedBy publisher id.
     * @return claimed events.
     */
    List<OutboxEvent> findByClaimedByAndPublishedAtIsNullOrderByCreatedAtAsc(String claimedBy);

    /**
     * Number of events that have not been published yet, including events
     * waiting for a retry.
     *
     * @return pending event count.
     */
    long countByPublishedAtIsNull();

    /**
     * Number of pending events whose retry time has arrived.
     *
     * @param now current time.
     * @return ready event count.
     */
    @Query("SELECT COUNT(o) FROM outbox_events o WHERE o.publishedAt IS NULL AND o.nextAttemptAt <= :now")
    long countReady(@Param("now") LocalDateTime now);

    /**
     * Creation time of the oldest unpublished event.
     *
     * @return oldest pending creation time, or {@code null} when the outbox is empty.
     */
    @Query("SELECT MIN(o.createdAt) FROM outbox_events o WHERE o.publishedAt IS NULL")
    LocalDateTime findOldestPendingCreatedAt();
}
