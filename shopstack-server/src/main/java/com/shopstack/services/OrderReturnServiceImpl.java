package com.shopstack.services;

import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.kafka.ReturnEventProducer;
import com.shopstack.model.Order;
import com.shopstack.model.OrderItem;
import com.shopstack.model.OrderReturn;
import com.shopstack.model.OrderReturnItem;
import com.shopstack.model.Product;
import com.shopstack.model.User;
import com.shopstack.model.dto.CreateReturnRequestDTO;
import com.shopstack.model.dto.OrderReturnDTO;
import com.shopstack.model.dto.PaginatedDTO;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.OrderReturnItemRepository;
import com.shopstack.repositories.OrderReturnRepository;
import com.shopstack.repositories.ProductRepository;
import com.shopstack.security.CurrentUser;
import com.shopstack.services.interfaces.OrderReturnService;
import com.shopstack.services.interfaces.UserService;
import com.shopstack.utils.Currency;
import com.shopstack.utils.OrderStatus;
import com.shopstack.utils.ReturnStatus;
import com.shopstack.utils.Role;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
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
import java.util.Set;

/**
 * Return request implementation.
 *
 * <p>Money always comes from the order-line snapshot, never from the client.
 * Creating a return locks the order, which serializes concurrent requests for
 * the same order and prevents returning more units than were bought.</p>
 */
@Service
@RequiredArgsConstructor
public class OrderReturnServiceImpl implements OrderReturnService {

    private static final Set<ReturnStatus> COMMITTED_STATUSES =
            Set.of(ReturnStatus.REQUESTED, ReturnStatus.APPROVED, ReturnStatus.REFUNDED);

    private final OrderReturnRepository returnRepository;
    private final OrderReturnItemRepository returnItemRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserService userService;
    private final ReturnStockService returnStockService;
    private final ReturnEventProducer returnEventProducer;

    @Override
    @Transactional
    public OrderReturnDTO createReturn(CreateReturnRequestDTO request) {
        User customer = currentUser();
        Order order = orderRepository.findByIdForUpdate(request.getOrderId())
                .orElseThrow(() -> new EntityNotFoundException("order_not_found"));

        if (order.getUser() == null || !order.getUser().getId().equals(customer.getId())) {
            throw new AccessDeniedException("access_denied");
        }
        if (order.getStatus() != OrderStatus.PAID && order.getStatus() != OrderStatus.FULFILLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "order_not_returnable");
        }

        Map<Long, OrderItem> orderItems = new LinkedHashMap<>();
        for (OrderItem item : order.getItems()) {
            orderItems.put(item.getId(), item);
        }

        OrderReturn orderReturn = new OrderReturn();
        orderReturn.setOrder(order);
        orderReturn.setRequestedBy(customer);
        orderReturn.setStatus(ReturnStatus.REQUESTED);
        orderReturn.setReason(request.getReason().trim());
        orderReturn.setCurrency(order.getCurrency() == null ? Currency.EUR : order.getCurrency());

        BigDecimal total = BigDecimal.ZERO;
        Map<Long, Integer> requestedPerLine = new LinkedHashMap<>();
        for (CreateReturnRequestDTO.Item requested : request.getItems()) {
            OrderItem orderItem = orderItems.get(requested.getOrderItemId());
            if (orderItem == null) {
                throw new InvalidInputException("return_item_not_in_order");
            }
            int quantity = requested.getQuantity();
            int alreadyRequested = requestedPerLine.merge(
                    orderItem.getId(), quantity, Integer::sum);
            long committed = returnItemRepository.sumCommittedQuantity(
                    order.getId(), orderItem.getId(), COMMITTED_STATUSES);
            if (alreadyRequested + committed > orderItem.getQuantity()) {
                throw new InvalidInputException("return_quantity_exceeded");
            }

            BigDecimal lineRefund = refundFor(orderItem, quantity);
            OrderReturnItem item = new OrderReturnItem();
            item.setOrderItemId(orderItem.getId());
            item.setProductId(orderItem.getProductId());
            item.setQuantity(quantity);
            item.setRefundAmount(lineRefund);
            orderReturn.addItem(item);
            total = total.add(lineRefund);
        }

        orderReturn.setRefundAmount(total.setScale(2, RoundingMode.HALF_UP));
        return toDto(returnRepository.save(orderReturn));
    }

    @Override
    @Transactional(readOnly = true)
    public PaginatedDTO<OrderReturnDTO> getMyReturns(int page, int size) {
        User customer = currentUser();
        Pageable pageable = PageRequest.of(page, size);
        Page<OrderReturn> returns = returnRepository
                .findByRequestedByIdOrderByCreatedAtDesc(customer.getId(), pageable);
        return toPage(returns, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public PaginatedDTO<OrderReturnDTO> getSellerReturns(int page, int size) {
        User seller = requireSellerOrAdmin();
        Pageable pageable = PageRequest.of(page, size);
        Page<OrderReturn> returns = returnRepository.findForSeller(seller.getId(), pageable);
        return toPage(returns, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public PaginatedDTO<OrderReturnDTO> getAllReturns(int page, int size) {
        requireAdmin();
        Pageable pageable = PageRequest.of(page, size);
        return toPage(returnRepository.findAll(pageable), pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderReturnDTO getReturn(Long returnId) {
        OrderReturn orderReturn = returnRepository.findById(returnId)
                .orElseThrow(() -> new EntityNotFoundException("return_not_found"));
        User caller = currentUser();
        if (!canSee(orderReturn, caller)) {
            throw new AccessDeniedException("access_denied");
        }
        return toDto(orderReturn);
    }

    @Override
    @Transactional
    public OrderReturnDTO approve(Long returnId) {
        OrderReturn orderReturn = returnRepository.findByIdForUpdate(returnId)
                .orElseThrow(() -> new EntityNotFoundException("return_not_found"));
        authorizeDecision(orderReturn);
        requireRequested(orderReturn);

        returnStockService.restore(orderReturn);
        orderReturn.transitionTo(ReturnStatus.APPROVED);
        orderReturn.setRefundError(null);
        returnRepository.save(orderReturn);

        // Same transaction as the approval: the refund request cannot be lost.
        returnEventProducer.sendRefundRequested(orderReturn);
        return toDto(orderReturn);
    }

    @Override
    @Transactional
    public OrderReturnDTO reject(Long returnId) {
        OrderReturn orderReturn = returnRepository.findByIdForUpdate(returnId)
                .orElseThrow(() -> new EntityNotFoundException("return_not_found"));
        authorizeDecision(orderReturn);
        requireRequested(orderReturn);

        orderReturn.transitionTo(ReturnStatus.REJECTED);
        return toDto(returnRepository.save(orderReturn));
    }

    /**
     * Applies a refund result delivered by the payment service.
     *
     * @param returnId return id.
     * @param succeeded whether Stripe confirmed the refund.
     * @param error failure detail.
     */
    @Transactional
    public void applyRefundResult(Long returnId, boolean succeeded, String error) {
        OrderReturn orderReturn = returnRepository.findByIdForUpdate(returnId)
                .orElseThrow(() -> new EntityNotFoundException("return_not_found"));

        if (orderReturn.getStatus() == ReturnStatus.REFUNDED) {
            return;
        }
        if (orderReturn.getStatus() != ReturnStatus.APPROVED) {
            throw new IllegalStateException("refund_for_unapproved_return:" + returnId);
        }

        if (succeeded) {
            orderReturn.transitionTo(ReturnStatus.REFUNDED);
            orderReturn.setRefundedAt(java.time.LocalDateTime.now());
            orderReturn.setRefundError(null);
        } else {
            orderReturn.setRefundError(error == null ? "refund_failed" : error);
        }
        returnRepository.save(orderReturn);
    }

    /**
     * Computes the refund for a quantity, prorating the line total (which already
     * includes tax) and rounding once per returned line.
     */
    private BigDecimal refundFor(OrderItem item, int quantity) {
        if (item.getLineTotal() == null || item.getQuantity() == null || item.getQuantity() <= 0) {
            throw new InvalidInputException("invalid_order_line");
        }
        return item.getLineTotal()
                .multiply(BigDecimal.valueOf(quantity))
                .divide(BigDecimal.valueOf(item.getQuantity()), 2, RoundingMode.HALF_UP);
    }

    private void requireRequested(OrderReturn orderReturn) {
        if (orderReturn.getStatus() != ReturnStatus.REQUESTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "invalid_return_status");
        }
    }

    /**
     * A seller may decide only when every returned product belongs to them. An
     * admin may decide any request.
     */
    private void authorizeDecision(OrderReturn orderReturn) {
        UserDetails caller = CurrentUser.require();
        if (hasAuthority(caller, Role.ADMIN)) {
            return;
        }
        if (!hasAuthority(caller, Role.SELLER)) {
            throw new AccessDeniedException("access_denied");
        }

        User seller = userService.getByUsername(caller.getUsername());
        if (!allProductsOwnedBy(orderReturn, seller.getId())) {
            throw new AccessDeniedException("access_denied");
        }
    }

    private boolean canSee(OrderReturn orderReturn, User caller) {
        if (hasAuthority(CurrentUser.require(), Role.ADMIN)) {
            return true;
        }
        if (orderReturn.getRequestedBy().getId().equals(caller.getId())) {
            return true;
        }
        if (!hasAuthority(CurrentUser.require(), Role.SELLER)) {
            return false;
        }
        // A mixed return is visible only to its owner and to an admin. Letting a
        // seller read it would expose the other sellers' lines and totals, and the
        // decision endpoint already requires every product to belong to the same
        // seller. Both checks use this method so the list and the detail agree.
        return allProductsOwnedBy(orderReturn, caller.getId());
    }

    /**
     * Returns whether every returned line refers to a product owned by the given
     * seller. A missing product (or a return without lines) fails closed.
     */
    private boolean allProductsOwnedBy(OrderReturn orderReturn, Long sellerId) {
        List<Long> productIds = orderReturn.getItems().stream()
                .map(OrderReturnItem::getProductId)
                .distinct()
                .toList();
        if (productIds.isEmpty()) {
            return false;
        }
        List<Product> products = productRepository.findAllById(productIds);
        if (products.size() != productIds.size()) {
            return false;
        }
        return products.stream().allMatch(product -> product.getUser() != null
                && product.getUser().getId().equals(sellerId));
    }

    private User requireSellerOrAdmin() {
        UserDetails caller = CurrentUser.require();
        if (!hasAuthority(caller, Role.SELLER) && !hasAuthority(caller, Role.ADMIN)) {
            throw new AccessDeniedException("access_denied");
        }
        return userService.getByUsername(caller.getUsername());
    }

    private void requireAdmin() {
        if (!hasAuthority(CurrentUser.require(), Role.ADMIN)) {
            throw new AccessDeniedException("access_denied");
        }
    }

    private User currentUser() {
        return userService.getByUsername(CurrentUser.require().getUsername());
    }

    private boolean hasAuthority(UserDetails userDetails, Role role) {
        for (GrantedAuthority authority : userDetails.getAuthorities()) {
            if (role.name().equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private PaginatedDTO<OrderReturnDTO> toPage(Page<OrderReturn> page, Pageable pageable) {
        List<OrderReturnDTO> data = new ArrayList<>();
        for (OrderReturn orderReturn : page.getContent()) {
            data.add(toDto(orderReturn));
        }
        return PaginatedDTO.buildPaginatedResponse(
                new PageImpl<>(data, pageable, page.getTotalElements()));
    }

    private OrderReturnDTO toDto(OrderReturn orderReturn) {
        OrderReturnDTO dto = new OrderReturnDTO();
        dto.setReturnId(orderReturn.getId());
        dto.setOrderId(orderReturn.getOrder().getId());
        dto.setStatus(orderReturn.getStatus());
        dto.setReason(orderReturn.getReason());
        dto.setRefundAmount(orderReturn.getRefundAmount());
        dto.setCurrency(orderReturn.getCurrency());
        dto.setCreatedAt(orderReturn.getCreatedAt() == null
                ? null : orderReturn.getCreatedAt().toInstant(ZoneOffset.UTC));
        dto.setRefundedAt(orderReturn.getRefundedAt() == null
                ? null : orderReturn.getRefundedAt().toInstant(ZoneOffset.UTC));
        dto.setRefundError(orderReturn.getRefundError());

        List<OrderReturnDTO.Item> items = new ArrayList<>();
        for (OrderReturnItem orderReturnItem : orderReturn.getItems()) {
            OrderReturnDTO.Item item = new OrderReturnDTO.Item();
            item.setOrderItemId(orderReturnItem.getOrderItemId());
            item.setProductId(orderReturnItem.getProductId());
            item.setQuantity(orderReturnItem.getQuantity());
            item.setRefundAmount(orderReturnItem.getRefundAmount());
            items.add(item);
        }
        dto.setItems(items);
        return dto;
    }
}
