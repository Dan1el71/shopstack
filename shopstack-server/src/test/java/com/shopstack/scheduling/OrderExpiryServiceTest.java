package com.shopstack.scheduling;

import com.shopstack.model.Order;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.services.OrderStockService;
import com.shopstack.utils.OrderStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The expiry transaction must cancel only stale unpaid orders and must release
 * stock exactly once.
 */
@ExtendWith(MockitoExtension.class)
class OrderExpiryServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderStockService orderStockService;

    @Mock
    private OrderExpiryMetrics metrics;

    private OrderExpiryService expiryService;
    private LocalDateTime cutoff;

    @BeforeEach
    void setUp() {
        expiryService = new OrderExpiryService(orderRepository, orderStockService, metrics);
        cutoff = LocalDateTime.now().minusMinutes(15);
    }

    @Test
    void cancelsAStalePendingOrderAndReleasesItsStock() {
        Order order = order(20L, OrderStatus.PAYMENT_PENDING, cutoff.minusMinutes(1));
        when(orderRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(order));

        assertTrue(expiryService.expireOrder(20L, cutoff));

        org.junit.jupiter.api.Assertions.assertEquals(OrderStatus.CANCELLED, order.getStatus());
        verify(orderStockService).release(order);
        verify(orderRepository).save(order);
        verify(metrics).recordExpired();
    }

    @Test
    void leavesARecentOrderAlone() {
        Order order = order(21L, OrderStatus.CREATED, cutoff.plusMinutes(1));
        when(orderRepository.findByIdForUpdate(21L)).thenReturn(Optional.of(order));

        assertFalse(expiryService.expireOrder(21L, cutoff));

        org.junit.jupiter.api.Assertions.assertEquals(OrderStatus.CREATED, order.getStatus());
        verifyNoInteractions(orderStockService);
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void leavesAPaidOrderAloneEvenWhenItIsOld() {
        Order order = order(22L, OrderStatus.PAID, cutoff.minusDays(1));
        when(orderRepository.findByIdForUpdate(22L)).thenReturn(Optional.of(order));

        assertFalse(expiryService.expireOrder(22L, cutoff));

        verifyNoInteractions(orderStockService);
        verify(metrics, never()).recordExpired();
    }

    private Order order(Long id, OrderStatus status, LocalDateTime createdAt) {
        Order order = new Order();
        order.setId(id);
        order.setStatus(status);
        order.setCreatedAt(createdAt);
        return order;
    }
}
