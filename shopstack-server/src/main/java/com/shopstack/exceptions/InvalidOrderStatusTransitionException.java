package com.shopstack.exceptions;

/**
 * Raised when a caller tries an order transition that the aggregate does not allow.
 */
public class InvalidOrderStatusTransitionException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message error code returned to the client.
     */
    public InvalidOrderStatusTransitionException(String message) {
        super(message);
    }
}
