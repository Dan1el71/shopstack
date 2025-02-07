package com.shopstack.services;

import com.shopstack.security.CurrentUser;

import com.shopstack.exceptions.CouldntUploadPhotoException;
import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.model.Cart;
import com.shopstack.model.CartItem;
import com.shopstack.model.Product;
import com.shopstack.model.User;
import com.shopstack.model.dto.ProductDTO;
import com.shopstack.repositories.CartItemRepository;
import com.shopstack.repositories.ProductRepository;
import com.shopstack.services.interfaces.ProductService;
import com.shopstack.services.interfaces.UserService;
import com.shopstack.utils.RequestBodyToEntityConverter;
import jakarta.persistence.EntityNotFoundException;
import lombok.AllArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Optional;

/**
 * Implementation for product service.
 */
@Service
@AllArgsConstructor
public class ProductServiceImpl implements ProductService {

    /**
     * Product repository.
     */
    private final ProductRepository productRepository;

    /**
     * User service.
     */
    private final UserService userService;

    /**
     * Cart item repository.
     */
    private final CartItemRepository cartItemRepository;

    /**
     * Returns the product.
     *
     * @param id is the product's id.
     * @return <code>Optional of Product</code>.
     */
    @Override
    public Product getProduct(Long id) {
        Optional<Product> productOptional = productRepository.findById(id);

        if (productOptional.isPresent()) {
            return productOptional.get();
        } else {
            throw new EntityNotFoundException("Product couldn't be found!");
        }
    }

    /**
     * Returns all the products.
     *
     * @return <code>Page of Products</code>
     */
    @Override
    public Page<Product> getAllProducts(Pageable pageable) {
        return productRepository.findAll(pageable);
    }

    /**
     * Searches for products using a query.
     *
     * @param query is the query.
     * @param pageable is the page object.
     *
     * @return <code>Page of Products</code>
     */
    @Override
    public Page<Product> search(String query, Pageable pageable) {
        return productRepository.findByNameContaining(query, pageable);
    }

    /**
     * Saves a product.
     *
     * @param product is the product's object.
     */
    @Override
    public void save(Product product) {
        productRepository.save(product);
    }

    /**
     * Deletes a product.
     *
     * @param id is the product's id.
     */
    @Override
    public void delete(Long id) {
        Product product = this.getProduct(id);
        UserDetails userDetails = CurrentUser.require();
        if (product.getUser() == null
                || !product.getUser().getUsername().equals(userDetails.getUsername())) {
            throw new AccessDeniedException("access_denied");
        }

        productRepository.delete(product);
    }

    /**
     * Returns seller's products.
     *
     * @param username is the seller's username.
     * @param pageable is the page details.
     *
     * @return Page of Products.
     */
    @Override
    public Page<Product> getSellerProducts(String username, Pageable pageable) {
        User user = userService.getByUsername(username);

        Long userId = user.getId();
        return productRepository.getProductsBySellerId(userId, pageable);
    }

    /**
     * Add product to the cart.
     *
     * @param id       is the product's id.
     * @param quantity is the quantity.
     */
    @Override
    public void addProductToCart(final Long id, final Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new InvalidInputException("quantity_value_error");
        }
        Product product = this.getProduct(id);

        UserDetails userDetails = CurrentUser.require();
        User user = userService.getByUsername(userDetails.getUsername());

        Cart cart = user.getCart();

        CartItem cartItem = new CartItem();
        cartItem.setCart(cart);
        cartItem.setProduct(product);
        cartItem.setQuantity(quantity);
        cartItem.setName(product.getName());
        cartItem.setPrice(product.getPrice());
        cartItemRepository.save(cartItem);
    }

    /**
     * Adds a new product.
     *
     * @param productDTO is the product DTO.
     * @return the product's id.
     */
    @Override
    public Long addProduct(ProductDTO productDTO) {
        Product product = RequestBodyToEntityConverter.convertToProduct(productDTO);

        UserDetails userDetails = CurrentUser.require();

        User user = userService.getByUsername(userDetails.getUsername());
        product.setUser(user);
        productRepository.save(product);

        return product.getId();
    }

    /**
     * Updates product photo.
     *
     * @param id    is the product's id.
     * @param photo is the product's photo.
     */
    @Override
    @CacheEvict(value = "productPhotos", key = "#id")
    public void updatePhoto(Long id, MultipartFile photo) {
        Product product = this.getProduct(id);

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth.getName();
        User user = userService.getByUsername(username);

        if (!product.getUser().getUsername().equals(user.getUsername())) {
            throw new AccessDeniedException("access_denied");
        }

        try {
            product.setPhoto(photo.getBytes());
        } catch (IOException e) {
            throw new CouldntUploadPhotoException("product_photo_not_uploaded");
        }

        productRepository.save(product);
    }

    /**
     * Updates product.
     *
     * @param id         is the product's id.
     * @param productDTO is the product DTO.
     */
    @Override
    public void updateProduct(Long id, ProductDTO productDTO) {
        Product product = this.getProduct(id);

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String currentUserUsername = auth.getName();
        String productSellerUsername = product.getUser().getUsername();

        if (!currentUserUsername.equals(productSellerUsername)) {
            throw new AccessDeniedException("access_denied");
        }

        product.setName(productDTO.getName());
        product.setCategories(productDTO.getCategories());
        product.setPrice(productDTO.getPrice());
        product.setDescription(productDTO.getDescription());
        if (productDTO.getStock() != null) {
            product.setStock(productDTO.getStock());
        }

        productRepository.save(product);
    }
}
