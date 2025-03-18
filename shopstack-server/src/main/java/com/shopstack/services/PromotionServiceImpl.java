package com.shopstack.services;

import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.model.Promotion;
import com.shopstack.model.PromotionRedemption;
import com.shopstack.model.dto.PaginatedDTO;
import com.shopstack.model.dto.PromotionDTO;
import com.shopstack.model.dto.PromotionRequestDTO;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PromotionRedemptionRepository;
import com.shopstack.repositories.PromotionRepository;
import com.shopstack.services.interfaces.PromotionService;
import com.shopstack.utils.PromotionType;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Promotion validation and administration.
 *
 * <p>Checkout calls {@link #apply(String, BigDecimal, Long, boolean)} with
 * {@code lock=true}. The pessimistic lock on the promotion row, together with
 * the unique order on {@code promotion_redemptions.order_id}, makes total and
 * per-user limits safe against concurrent checkouts and retries.</p>
 */
@Service
@RequiredArgsConstructor
public class PromotionServiceImpl implements PromotionService {

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    private final PromotionRepository promotionRepository;
    private final PromotionRedemptionRepository redemptionRepository;
    private final OrderRepository orderRepository;

    @Override
    @Transactional
    public PromotionApplication apply(String code, BigDecimal orderAmount, Long userId, boolean lock) {
        String normalized = normalizeCode(code);
        BigDecimal amount = money(orderAmount == null ? BigDecimal.ZERO : orderAmount);
        Promotion promotion = (lock
                ? promotionRepository.findByCodeForUpdate(normalized)
                : promotionRepository.findByCode(normalized))
                .orElseThrow(() -> new InvalidInputException("promotion_not_found"));

        requireUsable(promotion, amount, userId);

        BigDecimal discount = promotion.getType() == PromotionType.PERCENTAGE
                ? amount.multiply(promotion.getValue()).divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP)
                : promotion.getValue().min(amount);
        discount = discount.min(amount).setScale(2, RoundingMode.HALF_UP);
        if (discount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidInputException("promotion_not_applicable");
        }

        return new PromotionApplication(promotion.getId(), promotion.getCode(), discount,
                amount.subtract(discount).setScale(2, RoundingMode.HALF_UP));
    }

    @Override
    @Transactional
    public void recordRedemption(PromotionApplication application, Long orderId, Long userId) {
        if (application == null) {
            return;
        }
        if (redemptionRepository.existsByOrderId(orderId)) {
            return;
        }
        PromotionRedemption redemption = new PromotionRedemption();
        redemption.setPromotion(promotionRepository.getReferenceById(application.promotionId()));
        redemption.setOrder(orderRepository.getReferenceById(orderId));
        redemption.setUserId(userId);
        redemption.setCode(application.code());
        redemption.setDiscountAmount(application.discountAmount());
        redemption.setRedeemedAt(LocalDateTime.now());
        redemptionRepository.save(redemption);
    }

    @Override
    @Transactional
    public PromotionDTO create(PromotionRequestDTO request) {
        Promotion promotion = new Promotion();
        applyRequest(promotion, request, true);
        try {
            return toDto(promotionRepository.saveAndFlush(promotion));
        } catch (DataIntegrityViolationException exception) {
            throw new InvalidInputException("promotion_code_taken");
        }
    }

    @Override
    @Transactional
    public PromotionDTO update(Long promotionId, PromotionRequestDTO request) {
        Promotion promotion = promotionRepository.findById(promotionId)
                .orElseThrow(() -> new EntityNotFoundException("promotion_not_found"));
        applyRequest(promotion, request, false);
        try {
            return toDto(promotionRepository.saveAndFlush(promotion));
        } catch (DataIntegrityViolationException exception) {
            throw new InvalidInputException("promotion_code_taken");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PaginatedDTO<PromotionDTO> list(int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Promotion> promotions = promotionRepository.findAll(pageable);
        List<PromotionDTO> data = new ArrayList<>();
        for (Promotion promotion : promotions.getContent()) {
            data.add(toDto(promotion));
        }
        return PaginatedDTO.buildPaginatedResponse(
                new PageImpl<>(data, pageable, promotions.getTotalElements()));
    }

    @Override
    @Transactional(readOnly = true)
    public PromotionDTO get(Long promotionId) {
        return toDto(promotionRepository.findById(promotionId)
                .orElseThrow(() -> new EntityNotFoundException("promotion_not_found")));
    }

    private void requireUsable(Promotion promotion, BigDecimal amount, Long userId) {
        if (!promotion.isActive()) {
            throw new InvalidInputException("promotion_inactive");
        }
        LocalDateTime now = LocalDateTime.now();
        if (promotion.getValidFrom() != null && now.isBefore(promotion.getValidFrom())) {
            throw new InvalidInputException("promotion_not_started");
        }
        if (promotion.getValidUntil() != null && !now.isBefore(promotion.getValidUntil())) {
            throw new InvalidInputException("promotion_expired");
        }
        if (amount.compareTo(money(promotion.getMinimumOrderAmount())) < 0) {
            throw new InvalidInputException("promotion_minimum_not_met");
        }
        if (promotion.getMaxRedemptions() != null
                && redemptionRepository.countByPromotionId(promotion.getId())
                >= promotion.getMaxRedemptions()) {
            throw new InvalidInputException("promotion_redemption_limit_reached");
        }
        if (promotion.getMaxRedemptionsPerUser() != null
                && redemptionRepository.countByPromotionIdAndUserId(promotion.getId(), userId)
                >= promotion.getMaxRedemptionsPerUser()) {
            throw new InvalidInputException("promotion_per_user_limit_reached");
        }
    }

    private void applyRequest(Promotion promotion, PromotionRequestDTO request, boolean creating) {
        String code = normalizeCode(request.getCode());
        if (code.length() < 3 || code.length() > 64 || !code.matches("[A-Z0-9_-]+")) {
            throw new InvalidInputException("promotion_code_invalid");
        }
        if (request.getType() == null || request.getValue() == null) {
            throw new InvalidInputException("promotion_value_invalid");
        }
        BigDecimal value = money(request.getValue());
        if (value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidInputException("promotion_value_invalid");
        }
        if (request.getType() == PromotionType.PERCENTAGE
                && value.compareTo(ONE_HUNDRED) > 0) {
            throw new InvalidInputException("promotion_percentage_invalid");
        }
        if (request.getValidFrom() != null && request.getValidUntil() != null
                && !request.getValidFrom().isBefore(request.getValidUntil())) {
            throw new InvalidInputException("promotion_window_invalid");
        }

        promotion.setCode(code);
        promotion.setType(request.getType());
        promotion.setValue(value);
        promotion.setMinimumOrderAmount(money(request.getMinimumOrderAmount() == null
                ? BigDecimal.ZERO : request.getMinimumOrderAmount()));
        promotion.setValidFrom(request.getValidFrom());
        promotion.setValidUntil(request.getValidUntil());
        promotion.setMaxRedemptions(request.getMaxRedemptions());
        promotion.setMaxRedemptionsPerUser(request.getMaxRedemptionsPerUser());
        if (request.getActive() != null) {
            promotion.setActive(request.getActive());
        } else if (creating) {
            promotion.setActive(true);
        }
    }

    private String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new InvalidInputException("promotion_code_required");
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private PromotionDTO toDto(Promotion promotion) {
        PromotionDTO dto = new PromotionDTO();
        dto.setId(promotion.getId());
        dto.setCode(promotion.getCode());
        dto.setType(promotion.getType());
        dto.setValue(promotion.getValue());
        dto.setMinimumOrderAmount(promotion.getMinimumOrderAmount());
        dto.setValidFrom(promotion.getValidFrom());
        dto.setValidUntil(promotion.getValidUntil());
        dto.setMaxRedemptions(promotion.getMaxRedemptions());
        dto.setMaxRedemptionsPerUser(promotion.getMaxRedemptionsPerUser());
        dto.setActive(promotion.isActive());
        dto.setCreatedAt(promotion.getCreatedAt());
        return dto;
    }
}
