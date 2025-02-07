package com.shopstack.repositories;

import com.shopstack.model.Cart;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Carts' repository.
 */
@Repository
public interface CartRepository extends JpaRepository<Cart, Long> {

    /**
     * Loads a user's cart together with its items and their products.
     *
     * @param userId owner id.
     * @return the cart, if the user has one.
     */
    @Query("SELECT DISTINCT c FROM carts c LEFT JOIN FETCH c.items i LEFT JOIN FETCH i.product WHERE c.user.id = :userId")
    Optional<Cart> findByUserIdWithItems(@Param("userId") Long userId);
}
