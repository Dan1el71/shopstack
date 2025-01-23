package com.shopstack.kafka;

import com.shopstack.inbox.InboxEvent;
import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.events.PaymentResultEvent;
import com.shopstack.model.Payment;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PaymentRepository;
import com.shopstack.services.OrderStockService;
import com.shopstack.utils.OrderStatus;
import com.shopstack.utils.PaymentStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kafka payment events listener.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventListener {

    /**
     * Notification event producer.
     */
    private final NotificationEventProducer notificationEventProducer;

    /**
     * Payment repository.
     */
    private final PaymentRepository paymentRepository;

    /**
     * Order repository.
     */
    private final OrderRepository orderRepository;

    private final InboxEventRepository inboxEventRepository;

    /**
     * Releases the stock reservation when the payment fails.
     */
    private final OrderStockService orderStockService;

    /**
     * When payment result read - update payment status and send notification event to Kafka notification topic.
     *
     * @param event is the event read from Kafka topic.
     */
    @KafkaListener(
        topics = "payment.result",
        groupId = "main-server"
    )
    @Transactional
    public void onPaymentRequested(PaymentResultEvent event) {
        String eventId = event.eventId() != null
                ? event.eventId()
                : "payment-result:" + event.paymentId() + ":" + event.status();
        if (inboxEventRepository.existsById(eventId)) {
            log.info("Ignoring duplicate payment result event {}", eventId);
            return;
        }

        inboxEventRepository.saveAndFlush(new InboxEvent(eventId, "payment.result"));

        Payment payment = paymentRepository.findById(event.paymentId())
                .orElseThrow(() -> new IllegalStateException("payment_not_found:" + event.paymentId()));
        payment.setStatus(event.status());
        paymentRepository.save(payment);

        orderRepository.findByIdForUpdate(event.orderId()).ifPresent(order -> {
            OrderStatus current = order.getStatus();
            if (PaymentStatus.FAILED.equals(event.status())
                    && (current == OrderStatus.PAYMENT_PENDING || current == OrderStatus.PAYMENT_FAILED)) {
                // A failed payment must not keep units reserved forever. The
                // flag on the order makes this idempotent for duplicate events.
                orderStockService.release(order);
            }

            OrderStatus target = PaymentStatus.SUCCEEDED.equals(event.status())
                    ? OrderStatus.PAID
                    : PaymentStatus.FAILED.equals(event.status()) ? OrderStatus.PAYMENT_FAILED : null;
            if (target != null && current != target && current.canTransitionTo(target)) {
                order.transitionTo(target);
            }
            if (target != null || order.getStockRestoredAt() != null) {
                orderRepository.save(order);
            }
        });

        notificationEventProducer.sendPaymentNotificationRequested(event);
        log.info("Payment status updated to {} for payment ID {} (order ID {})", event.status(), event.paymentId(), event.orderId());
    }
}
