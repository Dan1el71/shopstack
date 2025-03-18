package com.shopstack.services.interfaces;

import com.shopstack.model.Product;
import com.shopstack.model.dto.ProductDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

/**
 * Interface for product service.
 */
public interface ProductService {

    /**
     * Returns the product.
     *
     * @param id is the product's id.
     * @return <code>Product</code>
     */
    Product getProduct(final Long id);

    /**
     * Returns all the products.
     *
     * @param pageable is the page object.
     *
     * @return <code>Page of Products</code>
     */
    Page<Product> getAllProducts(Pageable pageable);

    /**
     * Searches for products using a query.
     *
     * @param query is the query.
     * @param pageable is the page object.
     *
     * @return <code>Page of Products</code>
     */
    Page<Product> search(String query, Pageable pageable);

    /**
     * Saves a product.
     *
     * @param product is the product's object.
     */
    void save(final Product product);

    /**
     * Deletes a product.
     *
     * @param id is the product's id.
     */
    void delete(final Long id);

    /**
     * Returns seller's products.
     *
     * @param username is the seller's username.
     * @param pageable is the page details.
     *
     * @return Page of Products.
     */
    Page<Product> getSellerProducts(String username, Pageable pageable);

    /**
     * Add product to the cart.
     *
     * @param id       is the product's id.
     * @param quantity is the quantity.
     */
    void addProductToCart(final Long id, final Integer quantity);

    /**
     * Adds a new product.
     *
     * @param productDTO is the product DTO.
     * @return the product's id.
     */
    Long addProduct(final ProductDTO productDTO);

    /**
     * Updates product photo.
     *
     * @param id    is the product's id.
     * @param photo is the product's photo.
     */
    void updatePhoto(Long id, MultipartFile photo);

    /**
     * Updates product.
     *
     * @param id         is the product's id.
     * @param productDTO is the product DTO.
     */
    void updateProduct(Long id, ProductDTO productDTO);
}
