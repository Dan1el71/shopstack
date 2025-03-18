package com.shopstack.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Exposes the health of the transactional outbox to Prometheus.
 *
 * <p>Without these gauges a growing backlog is only visible by querying MySQL,
 * so the alert rules cannot page anyone before notifications or payment results
 * are visibly delayed.</p>
 */
@Component
public class OutboxMetrics {

    /**
     * Registers the outbox gauges. Gauges query the table when Prometheus
     * scrapes, so they never keep a stale in-memory counter.
     *
     * @param registry  Micrometer registry.
     * @param repository outbox repository.
     */
    public OutboxMetrics(MeterRegistry registry, OutboxEventRepository repository) {
        Gauge.builder("shopstack.outbox.pending.events", repository,
                        OutboxEventRepository::countByPublishedAtIsNull)
                .description("Unpublished outbox events, including retries")
                .register(registry);

        Gauge.builder("shopstack.outbox.ready.events", repository,
                        source -> source.countReady(LocalDateTime.now()))
                .description("Unpublished outbox events whose retry time has arrived")
                .register(registry);

        Gauge.builder("shopstack.outbox.oldest.pending.seconds", repository,
                        source -> oldestPendingSeconds(source.findOldestPendingCreatedAt()))
                .description("Age in seconds of the oldest unpublished outbox event")
                .register(registry);
    }

    private static double oldestPendingSeconds(LocalDateTime oldest) {
        if (oldest == null) {
            return 0D;
        }
        return Math.max(0L, Duration.between(oldest, LocalDateTime.now()).getSeconds());
    }
}
