package com.shopstack.outbox;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * The outbox alerts are only useful if the gauges expose the real backlog.
 */
@ExtendWith(MockitoExtension.class)
class OutboxMetricsTest {

    @Mock
    private OutboxEventRepository repository;

    @Test
    void gaugesReportPendingReadyAndOldestAge() {
        LocalDateTime oldest = LocalDateTime.now().minusSeconds(90);
        when(repository.countByPublishedAtIsNull()).thenReturn(12L);
        when(repository.countReady(any(LocalDateTime.class))).thenReturn(4L);
        when(repository.findOldestPendingCreatedAt()).thenReturn(oldest);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        new OutboxMetrics(registry, repository);

        assertEquals(12.0, registry.get("shopstack.outbox.pending.events").gauge().value());
        assertEquals(4.0, registry.get("shopstack.outbox.ready.events").gauge().value());
        assertEquals(90.0, registry.get("shopstack.outbox.oldest.pending.seconds")
                .gauge().value(), 2.0);
    }

    @Test
    void emptyOutboxReportsZeroAge() {
        when(repository.findOldestPendingCreatedAt()).thenReturn(null);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        new OutboxMetrics(registry, repository);

        assertEquals(0.0, registry.get("shopstack.outbox.oldest.pending.seconds").gauge().value());
    }
}
