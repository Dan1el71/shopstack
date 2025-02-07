package com.shopstack.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Refresh Token model.
 *
 * <p>Only the SHA-256 hash is stored. Tokens are rotated on every refresh; a token
 * that is presented twice is treated as stolen and the whole family is revoked.</p>
 */
@Entity(name = "refresh_tokens")
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class RefreshToken {

    /**
     * Refresh token's id.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * SHA-256 hash of the refresh token.
     */
    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    /**
     * Raw token. Never persisted; set only on creation/rotation so the controller can
     * put it in the HttpOnly cookie.
     */
    @Transient
    private String rawToken;

    /**
     * User associated with this refresh token.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /**
     * Identifier shared by every token descending from one login.
     */
    @Column(name = "family_id", nullable = false, length = 36)
    private String familyId = UUID.randomUUID().toString();

    /**
     * Token expiry date.
     */
    @Column(nullable = false)
    private Instant expiryDate;

    /**
     * Token creation date.
     */
    @Column(nullable = false)
    private Instant createdAt;

    /**
     * Whether the token has been revoked.
     */
    @Column(nullable = false)
    private boolean revoked = false;

    /**
     * When the token was rotated. A non-null value presented again means reuse.
     */
    @Column(name = "used_at")
    private Instant usedAt;

    /**
     * Hash of the token that replaced this one, for audit purposes.
     */
    @Column(name = "replaced_by_hash", length = 64)
    private String replacedByHash;
}
