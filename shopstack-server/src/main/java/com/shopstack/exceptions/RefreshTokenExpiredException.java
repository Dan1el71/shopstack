package com.shopstack.exceptions;

/**
 * Exception thrown when the user doesn't exist.
 */
public class RefreshTokenExpiredException extends RuntimeException {

    /**
     * Constructor;
     */
    public RefreshTokenExpiredException(final String message) {
        super(message);
    }
}
