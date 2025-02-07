package com.shopstack.repositories;

import com.shopstack.model.CartItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Cart Items' repository.
 */
@Repository
public interface CartItemRepository extends JpaRepository<CartItem, Long> {
    Page<CartItem> findAllByCartUserUsername(String username, Pageable pageable);

    @Query("SELECT SUM(c.price * c.quantity) FROM cart_items c WHERE c.cart.user.username = :username")
    Double getTotalPriceByUsername(@Param("username") String username);

    void deleteByCartId(final Long cartId);
}
