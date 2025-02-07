package com.shopstack.exceptions;

/**
 * Raised when a product does not have enough units for the requested quantity.
 */
public class InsufficientStockException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message error code returned to the client.
     */
    public InsufficientStockException(String message) {
        super(message);
    }
}
