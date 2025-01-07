package com.shopstack.repositories;

import com.shopstack.model.CartItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Collection;

/**
 * Cart Items' repository.
 */
@Repository
public interface CartItemRepository extends JpaRepository<CartItem, Long> {
    Page<CartItem> findAllByCartUserUsername(String username, Pageable pageable);

    @Query("SELECT SUM(c.price * c.quantity) FROM cart_items c WHERE c.cart.user.username = :username")
    BigDecimal getTotalPriceByUsername(@Param("username") String username);

    @Modifying
    @Query("DELETE FROM cart_items c WHERE c.cart.id = :cartId")
    void deleteByCartId(@Param("cartId") Long cartId);

    /**
     * Removes the ordered lines in one statement. A bulk delete avoids flushing a
     * half-updated CartItem graph while the order transaction is committing.
     *
     * @param cartId     owner cart id.
     * @param productIds ordered product ids; must not be empty.
     */
    @Modifying
    @Query("DELETE FROM cart_items c WHERE c.cart.id = :cartId AND c.product.id IN :productIds")
    void deleteOrderedLines(@Param("cartId") Long cartId,
                            @Param("productIds") Collection<Long> productIds);
}
