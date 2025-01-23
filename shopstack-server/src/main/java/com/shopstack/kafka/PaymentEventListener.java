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

        boolean paymentChanged = applyPaymentStatus(payment, event.status());
        if (paymentChanged) {
            paymentRepository.save(payment);
        }

        final boolean[] orderChanged = {false};
        orderRepository.findByIdForUpdate(event.orderId()).ifPresent(order -> {
            OrderStatus current = order.getStatus();

            if (PaymentStatus.FAILED.equals(event.status())) {
                if (current == OrderStatus.PAYMENT_PENDING || current == OrderStatus.PAYMENT_FAILED) {
                    // A failed payment must not keep units reserved forever. The
                    // flag on the order makes this idempotent for duplicate events.
                    orderStockService.release(order);
                }
                if (current != OrderStatus.PAYMENT_FAILED
                        && current.canTransitionTo(OrderStatus.PAYMENT_FAILED)) {
                    order.transitionTo(OrderStatus.PAYMENT_FAILED);
                    orderChanged[0] = true;
                }
            } else if (PaymentStatus.SUCCEEDED.equals(event.status())) {
                if (current == OrderStatus.CANCELLED) {
                    // The order was cancelled (and its stock released) before the
                    // late success arrived. The charge exists, so this needs an
                    // operator refund instead of silently re-opening the order.
                    log.error("Late SUCCEEDED payment {} for cancelled order {}; refund required",
                            event.paymentId(), event.orderId());
                } else {
                    if (order.getStockRestoredAt() != null) {
                        // The failure flow released the reservation. A charge
                        // that succeeds afterwards must reserve it again before
                        // the order can be marked paid.
                        orderStockService.reserve(order);
                        orderChanged[0] = true;
                    }
                    if (current != OrderStatus.PAID && current.canTransitionTo(OrderStatus.PAID)) {
                        order.transitionTo(OrderStatus.PAID);
                        orderChanged[0] = true;
                    }
                }
            }

            if (orderChanged[0] || order.getStockRestoredAt() != null) {
                orderRepository.save(order);
            }
        });

        if (paymentChanged || orderChanged[0]) {
            notificationEventProducer.sendPaymentNotificationRequested(event);
        } else {
            log.info("Ignoring regressive or duplicate payment result {} for payment {}",
                    event.status(), event.paymentId());
        }

        log.info("Payment status updated to {} for payment ID {} (order ID {})",
                event.status(), event.paymentId(), event.orderId());
    }

    /**
     * Applies a result without ever downgrading a payment that already succeeded.
     *
     * @return true when the local payment status changed.
     */
    private boolean applyPaymentStatus(Payment payment, PaymentStatus status) {
        if (status == null) {
            return false;
        }
        if (payment.getStatus() == PaymentStatus.SUCCEEDED) {
            return false;
        }
        if (payment.getStatus() == status) {
            return false;
        }
        payment.setStatus(status);
        return true;
    }
}
