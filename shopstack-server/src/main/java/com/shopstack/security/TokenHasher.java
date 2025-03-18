package com.shopstack.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Hashes opaque refresh tokens before they are persisted. The raw value only ever
 * exists in the client cookie and in memory while a request is processed.
 */
public final class TokenHasher {

    private TokenHasher() {
    }

    /**
     * Returns the SHA-256 hex digest of a token.
     *
     * @param token raw token.
     * @return 64 character hex hash.
     */
    public static String sha256(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
