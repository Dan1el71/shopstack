package com.shopstack.scheduling;

import com.shopstack.repositories.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The sweep feeds candidate ids to the per-order transaction and isolates
 * failures so one bad order does not stop the batch.
 */
@ExtendWith(MockitoExtension.class)
class OrderExpirySchedulerTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderExpiryService expiryService;

    @Mock
    private OrderExpiryMetrics metrics;

    private OrderExpiryScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new OrderExpiryScheduler(orderRepository, expiryService, metrics,
                Duration.ofMinutes(15), 10);
    }

    @Test
    void expiresEveryDueOrder() {
        when(orderRepository.findIdsByStatusInAndCreatedAtBefore(any(), any(), any()))
                .thenReturn(List.of(1L, 2L));
        when(expiryService.expireOrder(eq(1L), any())).thenReturn(true);
        when(expiryService.expireOrder(eq(2L), any())).thenReturn(true);

        scheduler.sweep();

        verify(expiryService).expireOrder(eq(1L), any());
        verify(expiryService).expireOrder(eq(2L), any());
    }

    @Test
    void aFailureDoesNotStopTheRestOfTheBatch() {
        when(orderRepository.findIdsByStatusInAndCreatedAtBefore(any(), any(), any()))
                .thenReturn(List.of(1L, 2L));
        when(expiryService.expireOrder(eq(1L), any()))
                .thenThrow(new IllegalStateException("lock timeout"));
        when(expiryService.expireOrder(eq(2L), any())).thenReturn(true);

        scheduler.sweep();

        verify(metrics).recordFailure();
        verify(expiryService).expireOrder(eq(2L), any());
    }
}
