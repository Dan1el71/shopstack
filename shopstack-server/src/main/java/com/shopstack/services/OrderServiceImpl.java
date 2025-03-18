package com.shopstack.services;

import com.shopstack.exceptions.InsufficientStockException;
import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.model.Cart;
import com.shopstack.model.CartItem;
import com.shopstack.model.Order;
import com.shopstack.model.OrderItem;
import com.shopstack.model.Payment;
import com.shopstack.model.Product;
import com.shopstack.model.User;
import com.shopstack.model.dto.CheckoutRequestDTO;
import com.shopstack.model.dto.OrderWithPaymentDTO;
import com.shopstack.model.dto.PaginatedDTO;
import com.shopstack.repositories.CartRepository;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PaymentRepository;
import com.shopstack.repositories.ProductRepository;
import com.shopstack.security.CurrentUser;
import com.shopstack.services.interfaces.OrderService;
import com.shopstack.services.interfaces.UserService;
import com.shopstack.utils.Currency;
import com.shopstack.utils.OrderStatus;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Implementation for order service.
 *
 * <p>Checkout never trusts client amounts. The cart is loaded from the database,
 * products are locked and re-priced, stock is checked and every total is computed
 * with {@link BigDecimal} inside a single transaction.</p>
 */
@Service
public class OrderServiceImpl implements OrderService {

    /**
     * Order repository.
     */
    private final OrderRepository orderRepository;

    /**
     * Payment repository.
     */
    private final PaymentRepository paymentRepository;

    /**
     * User service.
     */
    private final UserService userService;

    /**
     * Cart repository.
     */
    private final CartRepository cartRepository;

    /**
     * Product repository.
     */
    private final ProductRepository productRepository;

    /**
     * Tax rate applied to every line. EU catalogue prices are configured with the
     * desired rate; the default keeps the historic catalogue gross totals stable.
     */
    private final BigDecimal taxRate;

    /**
     * Constructor.
     *
     * @param orderRepository   order repository.
     * @param paymentRepository payment repository.
     * @param userService       user service.
     * @param cartRepository    cart repository.
     * @param productRepository product repository.
     * @param taxRate           tax rate expressed as a fraction (0.21 = 21%).
     */
    public OrderServiceImpl(OrderRepository orderRepository,
                            PaymentRepository paymentRepository,
                            UserService userService,
                            CartRepository cartRepository,
                            ProductRepository productRepository,
                            @Value("${shopstack.orders.tax-rate:0.00}") BigDecimal taxRate) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.userService = userService;
        this.cartRepository = cartRepository;
        this.productRepository = productRepository;
        this.taxRate = taxRate;
    }

    /**
     * Places a new order for the authenticated user's cart.
     *
     * @param request optional client selection of cart items; prices are ignored.
     * @return the new order's ID.
     */
    @Override
    @Transactional
    public Long placeOrder(CheckoutRequestDTO request) {
        UserDetails userDetails = CurrentUser.require();
        User user = userService.getByUsername(userDetails.getUsername());

        Cart cart = cartRepository.findByUserIdWithItems(user.getId())
                .orElseThrow(() -> new EntityNotFoundException("cart_not_found"));

        Map<Long, Integer> quantities = selectedQuantities(cart, request);

        Order order = new Order();
        order.setUser(user);
        order.setStatus(OrderStatus.CREATED);
        order.setCurrency(Currency.EUR);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;

        // Lock products in id order to keep concurrent checkouts deadlock-free.
        for (Map.Entry<Long, Integer> entry : new TreeMap<>(quantities).entrySet()) {
            Long productId = entry.getKey();
            int quantity = entry.getValue();

            Product product = productRepository.findByIdForUpdate(productId)
                    .orElseThrow(() -> new EntityNotFoundException("product_not_found"));

            if (quantity <= 0) {
                throw new InvalidInputException("quantity_value_error");
            }
            if (product.getStock() < quantity) {
                throw new InsufficientStockException("insufficient_stock");
            }

            product.setStock(product.getStock() - quantity);
            productRepository.save(product);

            BigDecimal unitPrice = money(product.getPrice());
            BigDecimal lineSubtotal = unitPrice.multiply(BigDecimal.valueOf(quantity))
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTax = lineSubtotal.multiply(taxRate).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = lineSubtotal.add(lineTax);

            OrderItem item = new OrderItem();
            item.setProductId(productId);
            item.setProductName(product.getName());
            item.setUnitPrice(unitPrice);
            item.setQuantity(quantity);
            item.setTaxAmount(lineTax);
            item.setLineSubtotal(lineSubtotal);
            item.setLineTotal(lineTotal);
            item.setCurrency(Currency.EUR);
            order.addItem(item);

            subtotal = subtotal.add(lineSubtotal);
            tax = tax.add(lineTax);
        }

        order.setSubtotalAmount(subtotal.setScale(2, RoundingMode.HALF_UP));
        order.setTaxAmount(tax.setScale(2, RoundingMode.HALF_UP));
        order.setTotalAmount(subtotal.add(tax).setScale(2, RoundingMode.HALF_UP));

        order = orderRepository.save(order);
        return order.getId();
    }

    /**
     * Resolves which persisted cart lines to order. Requested quantities must match
     * the cart: a caller cannot invent units or product ids.
     */
    private Map<Long, Integer> selectedQuantities(Cart cart, CheckoutRequestDTO request) {
        Map<Long, Integer> cartQuantities = new LinkedHashMap<>();
        for (CartItem item : cart.getItems()) {
            if (item.getProduct() == null || item.getQuantity() == null || item.getQuantity() <= 0) {
                throw new InvalidInputException("quantity_value_error");
            }
            cartQuantities.merge(item.getProduct().getId(), item.getQuantity(), Integer::sum);
        }

        if (cartQuantities.isEmpty()) {
            throw new InvalidInputException("cart_empty");
        }

        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            return cartQuantities;
        }

        Map<Long, Integer> selected = new LinkedHashMap<>();
        for (CheckoutRequestDTO.Item item : request.getItems()) {
            Integer available = cartQuantities.get(item.getProductId());
            if (available == null || item.getQuantity() == null || !available.equals(item.getQuantity())) {
                throw new InvalidInputException("cart_mismatch");
            }
            selected.merge(item.getProductId(), item.getQuantity(), Integer::sum);
        }
        return selected;
    }

    /**
     * Converts the catalogue price to a two-decimal monetary amount.
     */
    private BigDecimal money(Double price) {
        if (price == null || price <= 0) {
            throw new InvalidInputException("price_value_error");
        }
        return BigDecimal.valueOf(price).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Gets all orders for the current user with their payment information.
     *
     * @param page page number
     * @param size page size
     * @return paginated orders with payments.
     */
    @Override
    public PaginatedDTO<OrderWithPaymentDTO> getUserOrders(int page, int size) {
        UserDetails userDetails = CurrentUser.require();
        User user = userService.getByUsername(userDetails.getUsername());

        Pageable pageable = PageRequest.of(page, size);
        Page<Order> orderPage = orderRepository.findByUserIdOrderByCreatedAtDesc(user.getId(), pageable);

        List<OrderWithPaymentDTO> result = new ArrayList<>();

        for (Order order : orderPage.getContent()) {
            OrderWithPaymentDTO dto = new OrderWithPaymentDTO();
            dto.setOrderId(order.getId());
            dto.setSubtotalAmount(order.getSubtotalAmount());
            dto.setTaxAmount(order.getTaxAmount());
            dto.setTotalAmount(order.getTotalAmount());
            dto.setCurrency(order.getCurrency());
            dto.setOrderStatus(order.getStatus());
            dto.setCreatedAt(order.getCreatedAt() != null ? order.getCreatedAt().toInstant(ZoneOffset.UTC) : null);

            Payment payment = paymentRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId());
            if (payment != null) {
                dto.setPaymentId(payment.getId());
                dto.setPaymentAmount(payment.getAmount());
                dto.setPaymentCurrency(payment.getCurrency());
                dto.setPaymentStatus(payment.getStatus());
                dto.setPaymentCreatedAt(payment.getCreatedAt() != null ? payment.getCreatedAt().toInstant(ZoneOffset.UTC) : null);
            }

            result.add(dto);
        }

        Page<OrderWithPaymentDTO> dtoPage = new PageImpl<>(result, pageable, orderPage.getTotalElements());
        return PaginatedDTO.buildPaginatedResponse(dtoPage);
    }
}
