package com.shopstack.kafka;

import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.events.PaymentResultEvent;
import com.shopstack.model.Order;
import com.shopstack.model.OrderItem;
import com.shopstack.model.Payment;
import com.shopstack.model.Product;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.ProductRepository;
import com.shopstack.repositories.PaymentRepository;
import com.shopstack.services.OrderStockService;
import com.shopstack.utils.OrderStatus;
import com.shopstack.utils.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for PaymentEventListener.
 */
@ExtendWith(MockitoExtension.class)
class PaymentEventListenerTest {

    @Mock
    private NotificationEventProducer notificationEventProducer;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private InboxEventRepository inboxEventRepository;

    @Mock
    private ProductRepository productRepository;

    private PaymentEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new PaymentEventListener(
                notificationEventProducer, paymentRepository, orderRepository,
                inboxEventRepository, new OrderStockService(productRepository));
    }

    @Test
    void successfulResultUpdatesPaymentAndOrder() {
        Long orderId = 1L;
        Long paymentId = 100L;
        PaymentResultEvent event = new PaymentResultEvent(
                "result-1", orderId, paymentId, PaymentStatus.SUCCEEDED, null);

        Payment payment = new Payment();
        payment.setId(paymentId);
        payment.setStatus(PaymentStatus.PENDING);

        Order order = new Order();
        order.setId(orderId);
        order.setStatus(OrderStatus.PAYMENT_PENDING);

        when(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment));
        when(paymentRepository.save(any(Payment.class))).thenReturn(payment);
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenReturn(order);

        listener.onPaymentRequested(event);

        verify(inboxEventRepository).saveAndFlush(any());
        verify(paymentRepository).save(payment);
        verify(orderRepository).save(order);
        org.junit.jupiter.api.Assertions.assertEquals(OrderStatus.PAID, order.getStatus());
        verify(notificationEventProducer).sendPaymentNotificationRequested(event);
    }

    @Test
    void failedResultMovesOrderToPaymentFailed() {
        Long orderId = 2L;
        Long paymentId = 101L;
        PaymentResultEvent event = new PaymentResultEvent(
                "result-2", orderId, paymentId, PaymentStatus.FAILED, "declined");

        Payment payment = new Payment();
        payment.setId(paymentId);
        payment.setStatus(PaymentStatus.PENDING);

        OrderItem item = new OrderItem();
        item.setProductId(5L);
        item.setProductName("Phone");
        item.setQuantity(2);

        Order order = new Order();
        order.setId(orderId);
        order.setStatus(OrderStatus.PAYMENT_PENDING);
        order.addItem(item);

        Product product = new Product();
        product.setId(5L);
        product.setName("Phone");
        product.setStock(3);

        when(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(productRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Order.class))).thenReturn(order);

        listener.onPaymentRequested(event);

        org.junit.jupiter.api.Assertions.assertEquals(OrderStatus.PAYMENT_FAILED, order.getStatus());
        org.junit.jupiter.api.Assertions.assertEquals(5, product.getStock());
        org.junit.jupiter.api.Assertions.assertNotNull(order.getStockRestoredAt());
        verify(notificationEventProducer).sendPaymentNotificationRequested(event);
    }

    @Test
    void lateSucceededResultReopensTheOrderAndReservesStockAgain() {
        Long orderId = 4L;
        Long paymentId = 102L;
        PaymentResultEvent event = new PaymentResultEvent(
                "result-late-success", orderId, paymentId, PaymentStatus.SUCCEEDED, null);

        Payment payment = new Payment();
        payment.setId(paymentId);
        payment.setStatus(PaymentStatus.FAILED);

        OrderItem item = new OrderItem();
        item.setProductId(6L);
        item.setProductName("Tablet");
        item.setQuantity(2);

        Order order = new Order();
        order.setId(orderId);
        order.setStatus(OrderStatus.PAYMENT_FAILED);
        order.setStockRestoredAt(java.time.LocalDateTime.now());
        order.addItem(item);

        Product product = new Product();
        product.setId(6L);
        product.setName("Tablet");
        product.setStock(5);

        when(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(productRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Order.class))).thenReturn(order);

        listener.onPaymentRequested(event);

        org.junit.jupiter.api.Assertions.assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        org.junit.jupiter.api.Assertions.assertEquals(OrderStatus.PAID, order.getStatus());
        org.junit.jupiter.api.Assertions.assertEquals(3, product.getStock());
        org.junit.jupiter.api.Assertions.assertNull(order.getStockRestoredAt());
        verify(paymentRepository).save(payment);
        verify(notificationEventProducer).sendPaymentNotificationRequested(event);
    }

    @Test
    void failedResultNeverDowngradesASucceededPaymentOrOrder() {
        Long orderId = 5L;
        Long paymentId = 103L;
        PaymentResultEvent event = new PaymentResultEvent(
                "result-late-failure", orderId, paymentId, PaymentStatus.FAILED, "late failure");

        Payment payment = new Payment();
        payment.setId(paymentId);
        payment.setStatus(PaymentStatus.SUCCEEDED);

        Order order = new Order();
        order.setId(orderId);
        order.setStatus(OrderStatus.PAID);

        when(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        listener.onPaymentRequested(event);

        org.junit.jupiter.api.Assertions.assertEquals(PaymentStatus.SUCCEEDED, payment.getStatus());
        org.junit.jupiter.api.Assertions.assertEquals(OrderStatus.PAID, order.getStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
        verify(notificationEventProducer, never()).sendPaymentNotificationRequested(any());
    }

    @Test
    void paymentNotFoundThrows() {
        PaymentResultEvent event = new PaymentResultEvent(
                "result-3", 1L, 100L, PaymentStatus.SUCCEEDED, null);

        when(paymentRepository.findById(100L)).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () -> listener.onPaymentRequested(event));

        verify(paymentRepository, never()).save(any());
        verify(notificationEventProducer, never()).sendPaymentNotificationRequested(any());
    }

    @Test
    void duplicatePaymentResultIsIgnored() {
        PaymentResultEvent event = new PaymentResultEvent(
                "result-duplicate", 1L, 100L, PaymentStatus.SUCCEEDED, null);
        when(inboxEventRepository.existsById(event.eventId())).thenReturn(true);

        listener.onPaymentRequested(event);

        verify(inboxEventRepository, never()).saveAndFlush(any());
        verifyNoInteractions(paymentRepository, orderRepository, notificationEventProducer);
    }
}
