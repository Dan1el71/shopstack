package com.shopstack.kafka;

import com.shopstack.inbox.InboxEvent;
import com.shopstack.inbox.InboxEventRepository;
import com.shopstack.kafka.events.PaymentResultEvent;
import com.shopstack.model.Payment;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PaymentRepository;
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

        orderRepository.findById(event.orderId()).ifPresent(order -> {
            OrderStatus target = PaymentStatus.SUCCEEDED.equals(event.status())
                    ? OrderStatus.PAID
                    : PaymentStatus.FAILED.equals(event.status()) ? OrderStatus.PAYMENT_FAILED : null;
            if (target != null && order.getStatus() != target && order.getStatus().canTransitionTo(target)) {
                order.transitionTo(target);
                orderRepository.save(order);
            }
        });

        notificationEventProducer.sendPaymentNotificationRequested(event);
        log.info("Payment status updated to {} for payment ID {} (order ID {})", event.status(), event.paymentId(), event.orderId());
    }
}
