package com.shopstack.services;

import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.kafka.PaymentEventProducer;
import com.shopstack.kafka.events.PaymentRequestedEvent;
import com.shopstack.model.Order;
import com.shopstack.model.Payment;
import com.shopstack.model.dto.PaymentDTO;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PaymentRepository;
import com.shopstack.security.CurrentUser;
import com.shopstack.services.interfaces.PaymentService;
import com.shopstack.utils.Currency;
import com.shopstack.utils.OrderStatus;
import com.shopstack.utils.PaymentStatus;
import jakarta.persistence.EntityNotFoundException;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Implementation for payment service.
 */
@Service
@AllArgsConstructor
public class PaymentServiceImpl implements PaymentService {

    /**
     * Payment repository.
     */
    private final PaymentRepository paymentRepository;

    /**
     * Order repository.
     */
    private final OrderRepository orderRepository;

    /**
     * Kafka Payment event producer.
     */
    private final PaymentEventProducer paymentEventProducer;

    /**
     * Re-reserves stock when a failed payment is retried.
     */
    private final OrderStockService orderStockService;

    /**
     * Sends an event to Kafka topic to process the payment for an order.
     *
     * @param orderId is the payment's order ID.
     * @param paymentDTO is the payment's DTO.
     */
    @Override
    @Transactional
    public void pay(Long orderId, PaymentDTO paymentDTO, String idempotencyKey) {
        Payment existingPayment = paymentRepository.findByIdempotencyKey(idempotencyKey).orElse(null);
        if (existingPayment != null) {
            ensureSameOrder(existingPayment, orderId);
            return;
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new EntityNotFoundException("order_not_found"));

        UserDetails userDetails = CurrentUser.require();
        if (order.getUser() == null || !order.getUser().getUsername().equals(userDetails.getUsername())) {
            throw new AccessDeniedException("access_denied");
        }

        if (paymentDTO.getOrderId() != null && !paymentDTO.getOrderId().equals(orderId)) {
            throw new InvalidInputException("order_mismatch");
        }
        Payment latestPayment = paymentRepository.findFirstByOrderIdOrderByIdDesc(orderId);
        if (latestPayment != null && latestPayment.getStatus() != PaymentStatus.FAILED) {
            return;
        }

        if (order.getStatus() == OrderStatus.PAYMENT_FAILED) {
            // The failure flow released the reservation; take it again before
            // asking the payment service to charge the retry.
            orderStockService.reserve(order);
        }

        if (order.getStatus() == OrderStatus.CREATED || order.getStatus() == OrderStatus.PAYMENT_FAILED) {
            order.transitionTo(OrderStatus.PAYMENT_PENDING);
            orderRepository.save(order);
        } else if (order.getStatus() != OrderStatus.PAYMENT_PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "order_not_payable");
        }

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setAmount(order.getTotalAmount());
        payment.setCurrency(order.getCurrency());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setIdempotencyKey(idempotencyKey);
        payment = paymentRepository.saveAndFlush(payment);

        String currency = order.getCurrency() == null ? Currency.EUR : order.getCurrency();
        PaymentRequestedEvent event = new PaymentRequestedEvent(
                UUID.randomUUID().toString(), payment.getId(), orderId,
                order.getTotalAmount(), currency, paymentDTO.getStripeToken(), idempotencyKey
        );
        paymentEventProducer.sendPaymentRequested(event);
    }

    private void ensureSameOrder(Payment payment, Long orderId) {
        if (!payment.getOrder().getId().equals(orderId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "idempotency_key_reused");
        }
    }
}
