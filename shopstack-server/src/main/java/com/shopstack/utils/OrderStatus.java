package com.shopstack.utils;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Order status and the only transitions the order aggregate accepts.
 *
 * <p>The happy path is {@code CREATED -> PAYMENT_PENDING -> PAID -> FULFILLED};
 * {@code CANCELLED} is terminal. A failed payment can be retried, which moves the
 * order back to {@code PAYMENT_PENDING}, or completed by a late Stripe webhook,
 * which moves it directly from {@code PAYMENT_FAILED} to {@code PAID}.</p>
 */
public enum OrderStatus {
    CREATED,
    PAYMENT_PENDING,
    PAID,
    PAYMENT_FAILED,
    FULFILLED,
    CANCELLED;

    private static final Map<OrderStatus, Set<OrderStatus>> TRANSITIONS = new EnumMap<>(OrderStatus.class);

    static {
        TRANSITIONS.put(CREATED, EnumSet.of(PAYMENT_PENDING, CANCELLED));
        TRANSITIONS.put(PAYMENT_PENDING, EnumSet.of(PAID, PAYMENT_FAILED, CANCELLED));
        TRANSITIONS.put(PAYMENT_FAILED, EnumSet.of(PAYMENT_PENDING, PAID, CANCELLED));
        TRANSITIONS.put(PAID, EnumSet.of(FULFILLED, CANCELLED));
        TRANSITIONS.put(FULFILLED, EnumSet.of(CANCELLED));
        TRANSITIONS.put(CANCELLED, EnumSet.noneOf(OrderStatus.class));
    }

    /**
     * Returns whether a transition from this status to {@code next} is allowed.
     *
     * @param next target status.
     * @return true when the transition is part of the order state machine.
     */
    public boolean canTransitionTo(OrderStatus next) {
        return TRANSITIONS.getOrDefault(this, Set.of()).contains(next);
    }
}
