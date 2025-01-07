package com.shopstack.repositories;

import com.shopstack.model.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Products' repository.
 */
@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {

    /**
     * Return seller's products.
     *
     * @param userId is the seller's id.
     *
     * @return List of Products.
     */
    @Query(
            value = "SELECT * FROM products p WHERE p.user_id = ?1",
            countQuery = "SELECT count(*) FROM products p WHERE p.user_id = ?1",
            nativeQuery = true
    )
    Page<Product> getProductsBySellerId(Long userId, Pageable pageable);

    /**
     * Returns products that contain the query in their name.
     *
     * @param query is the query.
     * @param pageable is the pageable object.
     *
     * @return The page of products.
     */
    Page<Product> findByNameContaining(String query, Pageable pageable);

    /**
     * Loads a product while taking a write lock. Checkout uses this row lock to
     * decrement stock without overselling.
     *
     * @param id product id.
     * @return the locked product, if it exists.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM products p WHERE p.id = :id")
    Optional<Product> findByIdForUpdate(@Param("id") Long id);
}
