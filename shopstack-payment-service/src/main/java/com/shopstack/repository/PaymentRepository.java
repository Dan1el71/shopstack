package com.shopstack.repository;

import com.shopstack.model.Payment;
import com.shopstack.utils.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Payments' repository.
 */
@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {

	Optional<Payment> findByPaymentId(Long paymentId);

	Optional<Payment> findByStripePaymentId(String stripePaymentId);

	Optional<Payment> findFirstByOrderIdAndStatusOrderByIdDesc(Long orderId, PaymentStatus status);
}
