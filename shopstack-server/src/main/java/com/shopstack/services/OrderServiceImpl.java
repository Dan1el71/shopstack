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
import com.shopstack.model.dto.PromotionQuoteDTO;
import com.shopstack.repositories.CartItemRepository;
import com.shopstack.repositories.CartRepository;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PaymentRepository;
import com.shopstack.repositories.ProductRepository;
import com.shopstack.security.CurrentUser;
import com.shopstack.services.interfaces.OrderService;
import com.shopstack.services.interfaces.PromotionService;
import com.shopstack.services.interfaces.PromotionService.PromotionApplication;
import com.shopstack.services.interfaces.UserService;
import com.shopstack.utils.Currency;
import com.shopstack.utils.OrderStatus;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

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
     * Cart item repository.
     */
    private final CartItemRepository cartItemRepository;

    /**
     * Product repository.
     */
    private final ProductRepository productRepository;

    /**
     * Stock reservation and release.
     */
    private final OrderStockService orderStockService;

    /**
     * Promotion validation and redemption recording.
     */
    private final PromotionService promotionService;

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
     * @param cartRepository     cart repository.
     * @param cartItemRepository cart item repository.
     * @param productRepository  product repository.
     * @param orderStockService  stock reservation service.
     * @param promotionService   coupon validation service.
     * @param taxRate            tax rate expressed as a fraction (0.21 = 21%).
     */
    public OrderServiceImpl(OrderRepository orderRepository,
                            PaymentRepository paymentRepository,
                            UserService userService,
                            CartRepository cartRepository,
                            CartItemRepository cartItemRepository,
                            ProductRepository productRepository,
                            OrderStockService orderStockService,
                            PromotionService promotionService,
                            @Value("${shopstack.orders.tax-rate:0.00}") BigDecimal taxRate) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.userService = userService;
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.productRepository = productRepository;
        this.orderStockService = orderStockService;
        this.promotionService = promotionService;
        this.taxRate = taxRate;
    }

    /**
     * Places a new order for the authenticated user's cart.
     *
     * @param request        optional client selection of cart items; prices are ignored.
     * @param idempotencyKey client-supplied key that makes retries return the same order.
     * @return the new or previously created order's ID.
     */
    @Override
    @Transactional
    public Long placeOrder(CheckoutRequestDTO request, String idempotencyKey) {
        String key = normalizeIdempotencyKey(idempotencyKey);
        UserDetails userDetails = CurrentUser.require();
        User user = userService.getByUsername(userDetails.getUsername());

        Order previous = orderRepository.findByUserIdAndIdempotencyKey(user.getId(), key).orElse(null);
        if (previous != null) {
            return previous.getId();
        }

        Cart cart = cartRepository.findByUserIdWithItems(user.getId())
                .orElseThrow(() -> new EntityNotFoundException("cart_not_found"));

        Map<Long, Integer> quantities = selectedQuantities(cart, request);

        Order order = new Order();
        order.setUser(user);
        order.setIdempotencyKey(key);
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
        BigDecimal grossTotal = subtotal.add(tax).setScale(2, RoundingMode.HALF_UP);

        // Coupons are validated and priced server-side. The promotion row is
        // locked until this transaction commits, so concurrent checkouts cannot
        // exceed its total or per-user redemption limits.
        PromotionApplication promotion = null;
        if (request != null && request.getPromotionCode() != null
                && !request.getPromotionCode().isBlank()) {
            promotion = promotionService.apply(
                    request.getPromotionCode(), grossTotal, user.getId(), true);
            order.setPromotionCode(promotion.code());
            order.setDiscountAmount(promotion.discountAmount());
            allocateDiscount(order, promotion.discountAmount(), grossTotal);
            order.setTotalAmount(promotion.finalAmount());
        } else {
            order.setDiscountAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            order.setTotalAmount(grossTotal);
        }

        try {
            order = orderRepository.saveAndFlush(order);
        } catch (DataIntegrityViolationException e) {
            // A concurrent retry with the same key won the race. The unique
            // constraint rolled back the whole transaction, including the stock
            // reservation, so no units are lost.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "order_idempotency_conflict");
        }

        if (promotion != null) {
            try {
                promotionService.recordRedemption(promotion, order.getId(), user.getId());
            } catch (DataIntegrityViolationException e) {
                // The unique order anchor rejected a duplicate redemption; the
                // whole checkout (order and stock) rolls back.
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "promotion_redemption_conflict");
            }
        }

        // Checkout consumes the lines that were ordered. Keeping them would let a
        // later accidental submission create a second order even when the client
        // loses its key; unselected lines remain in the cart.
        cartItemRepository.deleteOrderedLines(cart.getId(), quantities.keySet());
        return order.getId();
    }

    /**
     * Quotes a coupon against the current cart without reserving stock. The
     * returned amount is a hint for the storefront; checkout recomputes it.
     *
     * @param code coupon code.
     * @return discount and payable total.
     */
    @Override
    @Transactional(readOnly = true)
    public PromotionQuoteDTO quotePromotion(String code) {
        String normalized = code == null ? "" : code.trim();
        if (normalized.isEmpty()) {
            throw new InvalidInputException("promotion_code_required");
        }
        UserDetails userDetails = CurrentUser.require();
        User user = userService.getByUsername(userDetails.getUsername());
        Cart cart = cartRepository.findByUserIdWithItems(user.getId())
                .orElseThrow(() -> new EntityNotFoundException("cart_not_found"));

        Map<Long, Integer> quantities = selectedQuantities(cart, null);
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> entry : new TreeMap<>(quantities).entrySet()) {
            Product product = productRepository.findById(entry.getKey())
                    .orElseThrow(() -> new EntityNotFoundException("product_not_found"));
            BigDecimal lineSubtotal = money(product.getPrice())
                    .multiply(BigDecimal.valueOf(entry.getValue()))
                    .setScale(2, RoundingMode.HALF_UP);
            subtotal = subtotal.add(lineSubtotal);
            tax = tax.add(lineSubtotal.multiply(taxRate).setScale(2, RoundingMode.HALF_UP));
        }
        subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);
        tax = tax.setScale(2, RoundingMode.HALF_UP);
        BigDecimal grossTotal = subtotal.add(tax).setScale(2, RoundingMode.HALF_UP);

        PromotionApplication application = promotionService.apply(
                normalized, grossTotal, user.getId(), false);

        PromotionQuoteDTO quote = new PromotionQuoteDTO();
        quote.setCode(application.code());
        quote.setSubtotalAmount(subtotal);
        quote.setTaxAmount(tax);
        quote.setDiscountAmount(application.discountAmount());
        quote.setTotalAmount(application.finalAmount());
        quote.setCurrency(Currency.EUR);
        return quote;
    }

    /**
     * Spreads the promotion discount across the order lines in proportion to
     * their gross totals. The last line receives the rounding remainder, and
     * each line total becomes what the buyer actually paid for those units, so
     * returns cannot refund more than the order charged.
     */
    private void allocateDiscount(Order order, BigDecimal discount, BigDecimal grossTotal) {
        if (discount == null || discount.compareTo(BigDecimal.ZERO) <= 0
                || grossTotal.compareTo(BigDecimal.ZERO) <= 0 || order.getItems().isEmpty()) {
            return;
        }
        BigDecimal remaining = discount.min(grossTotal).setScale(2, RoundingMode.HALF_UP);
        List<OrderItem> items = order.getItems();
        for (int index = 0; index < items.size(); index++) {
            OrderItem item = items.get(index);
            BigDecimal allocated;
            if (index == items.size() - 1) {
                allocated = remaining.min(item.getLineTotal());
            } else {
                // Round down every line, then the last line takes the remainder.
                allocated = discount.multiply(item.getLineTotal())
                        .divide(grossTotal, 2, RoundingMode.DOWN)
                        .min(item.getLineTotal())
                        .min(remaining);
            }
            item.setDiscountAmount(allocated);
            item.setLineTotal(item.getLineTotal().subtract(allocated)
                    .setScale(2, RoundingMode.HALF_UP));
            remaining = remaining.subtract(allocated);
        }
        // A tiny last line can leave rounding cents. Take them from any line that
        // still has value, so the sum of the lines always equals the order total.
        for (OrderItem item : items) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal extra = remaining.min(item.getLineTotal());
            item.setDiscountAmount(item.getDiscountAmount().add(extra)
                    .setScale(2, RoundingMode.HALF_UP));
            item.setLineTotal(item.getLineTotal().subtract(extra)
                    .setScale(2, RoundingMode.HALF_UP));
            remaining = remaining.subtract(extra);
        }
    }

    /**
     * Cancels an order that has not been paid and releases its stock reservation.
     *
     * @param orderId order to cancel.
     */
    @Override
    @Transactional
    public void cancelOrder(Long orderId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new EntityNotFoundException("order_not_found"));

        UserDetails userDetails = CurrentUser.require();
        if (order.getUser() == null || !order.getUser().getUsername().equals(userDetails.getUsername())) {
            throw new AccessDeniedException("access_denied");
        }

        if (order.getStatus() == OrderStatus.CANCELLED) {
            orderStockService.release(order);
            return;
        }
        if (order.getStatus() == OrderStatus.PAID || order.getStatus() == OrderStatus.FULFILLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "order_not_cancellable");
        }

        order.transitionTo(OrderStatus.CANCELLED);
        orderStockService.release(order);
        orderRepository.save(order);
    }

    /**
     * Trims and rejects blank idempotency keys. The controller enforces this too;
     * the service keeps the invariant when called internally.
     */
    private String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new InvalidInputException("idempotency_key_required");
        }
        String key = idempotencyKey.trim();
        if (key.length() > 255) {
            throw new InvalidInputException("idempotency_key_invalid");
        }
        return key;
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

        Map<Long, Long> requestedPerProduct = new LinkedHashMap<>();
        for (CheckoutRequestDTO.Item item : request.getItems()) {
            if (item.getProductId() == null || item.getQuantity() == null
                    || item.getQuantity() <= 0 || !cartQuantities.containsKey(item.getProductId())) {
                throw new InvalidInputException("cart_mismatch");
            }
            requestedPerProduct.merge(item.getProductId(), item.getQuantity().longValue(), Long::sum);
        }

        // A request may split one cart line into several entries, but the sum for
        // a product is what gets ordered. Validate the sum, not each entry: two
        // entries of the same product must never order more units than the cart
        // holds. The sum must equal the persisted quantity because checkout
        // deletes the whole selected cart line; a partial quantity would silently
        // discard the remaining units. Long math makes the accumulation
        // overflow-proof for a crafted request.
        Map<Long, Integer> selected = new LinkedHashMap<>();
        for (Map.Entry<Long, Long> entry : requestedPerProduct.entrySet()) {
            long available = cartQuantities.get(entry.getKey()).longValue();
            if (entry.getValue() != available) {
                throw new InvalidInputException("cart_mismatch");
            }
            selected.put(entry.getKey(), (int) available);
        }
        return selected;
    }

    /**
     * Converts the catalogue price to a two-decimal monetary amount.
     */
    private BigDecimal money(BigDecimal price) {
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidInputException("price_value_error");
        }
        return price.setScale(2, RoundingMode.HALF_UP);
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
            result.add(toDto(order));
        }

        Page<OrderWithPaymentDTO> dtoPage = new PageImpl<>(result, pageable, orderPage.getTotalElements());
        return PaginatedDTO.buildPaginatedResponse(dtoPage);
    }

    /**
     * Returns one order with its latest payment. Only the owner may read it.
     *
     * @param orderId order id.
     * @return order and latest payment.
     */
    @Override
    public OrderWithPaymentDTO getOrder(Long orderId) {
        UserDetails userDetails = CurrentUser.require();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new EntityNotFoundException("order_not_found"));

        if (order.getUser() == null || !order.getUser().getUsername().equals(userDetails.getUsername())) {
            throw new AccessDeniedException("access_denied");
        }
        return toDto(order);
    }

    private OrderWithPaymentDTO toDto(Order order) {
        OrderWithPaymentDTO dto = new OrderWithPaymentDTO();
        dto.setOrderId(order.getId());
        dto.setSubtotalAmount(order.getSubtotalAmount());
        dto.setTaxAmount(order.getTaxAmount());
        dto.setTotalAmount(order.getTotalAmount());
        dto.setPromotionCode(order.getPromotionCode());
        dto.setDiscountAmount(order.getDiscountAmount());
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
        return dto;
    }
}
