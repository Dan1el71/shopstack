package com.shopstack.utils;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Return lifecycle.
 *
 * <p>{@code REQUESTED -> APPROVED -> REFUNDED} is the happy path. A seller or
 * administrator may reject a request while it is still {@code REQUESTED}; both
 * {@code REJECTED} and {@code REFUNDED} are terminal.</p>
 */
public enum ReturnStatus {
    REQUESTED,
    APPROVED,
    REJECTED,
    REFUNDED;

    private static final Map<ReturnStatus, Set<ReturnStatus>> TRANSITIONS =
            new EnumMap<>(ReturnStatus.class);

    static {
        TRANSITIONS.put(REQUESTED, EnumSet.of(APPROVED, REJECTED));
        TRANSITIONS.put(APPROVED, EnumSet.of(REFUNDED));
        TRANSITIONS.put(REJECTED, EnumSet.noneOf(ReturnStatus.class));
        TRANSITIONS.put(REFUNDED, EnumSet.noneOf(ReturnStatus.class));
    }

    /**
     * Returns whether a transition is allowed.
     *
     * @param next target status.
     * @return true when the transition belongs to the state machine.
     */
    public boolean canTransitionTo(ReturnStatus next) {
        return TRANSITIONS.getOrDefault(this, Set.of()).contains(next);
    }
}
