package com.shopstack.exceptions;

/**
 * Exception thrown when the user doesn't exist.
 */
public class RefreshTokenRevokedException extends RuntimeException {

    /**
     * Constructor;
     */
    public RefreshTokenRevokedException(final String message) {
        super(message);
    }
}
