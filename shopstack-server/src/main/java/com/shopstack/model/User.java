package com.shopstack.model;

import com.fasterxml.jackson.annotation.JsonManagedReference;
import com.shopstack.model.base.NamedEntity;
import com.shopstack.utils.UserStatus;
import jakarta.annotation.Nullable;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashSet;
import java.util.Set;

/**
 * JPA Entity for a user.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity(name = "users")
@Table(name = "users")
public class User extends NamedEntity {

    /**
     * User's cart.
     */
    @OneToOne(cascade = CascadeType.ALL)
    @JoinColumn(name = "cart_id", referencedColumnName = "id")
    private Cart cart;

    /**
     * User's products.
     */
    @JsonManagedReference
    @OneToMany(mappedBy = "id", cascade = CascadeType.ALL)
    private Set<Product> products;

    /**
     * User's email.
     */
    private String email;

    /**
     * User's username.
     */
    private String username;

    /**
     * User's password.
     */
    private String password;

    /**
     * User's roles.
     */
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id", referencedColumnName = "id"), inverseJoinColumns = @JoinColumn(name = "role_id", referencedColumnName = "id"))
    private Set<Role> roles = new HashSet<>();

    /**
     * User's photo.
     */
    @Lob
    @Column(name = "photo", length = 100000)
    @Nullable
    private byte[] photo;

    /**
     * Monotonic token generation. Every access token carries the version that
     * was current when it was issued; incrementing it revokes every outstanding
     * access token for the account immediately.
     */
    @Column(name = "token_version", nullable = false)
    private long tokenVersion = 0;

    /**
     * Account status. Disabled accounts cannot sign in or keep using an access
     * token issued before the change.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private UserStatus status = UserStatus.ACTIVE;
}
