package com.shopstack.services;

import com.shopstack.exceptions.InvalidInputException;
import com.shopstack.model.Promotion;
import com.shopstack.model.dto.PromotionRequestDTO;
import com.shopstack.repositories.OrderRepository;
import com.shopstack.repositories.PromotionRedemptionRepository;
import com.shopstack.repositories.PromotionRepository;
import com.shopstack.services.interfaces.PromotionService.PromotionApplication;
import com.shopstack.utils.PromotionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Coupon validation, discount arithmetic and usage limits.
 */
@ExtendWith(MockitoExtension.class)
class PromotionServiceImplTest {

    @Mock
    private PromotionRepository promotionRepository;

    @Mock
    private PromotionRedemptionRepository redemptionRepository;

    @Mock
    private OrderRepository orderRepository;

    private PromotionServiceImpl promotionService;
    private Promotion promotion;

    @BeforeEach
    void setUp() {
        promotionService = new PromotionServiceImpl(
                promotionRepository, redemptionRepository, orderRepository);

        promotion = new Promotion();
        promotion.setId(7L);
        promotion.setCode("SAVE10");
        promotion.setType(PromotionType.PERCENTAGE);
        promotion.setValue(new BigDecimal("10.00"));
        promotion.setMinimumOrderAmount(new BigDecimal("5.00"));
        promotion.setActive(true);
    }

    @Test
    void appliesAPercentageToTheGrossOrderAmount() {
        when(promotionRepository.findByCode("SAVE10")).thenReturn(Optional.of(promotion));

        PromotionApplication application = promotionService.apply(
                " save10 ", new BigDecimal("20.00"), 1L, false);

        assertEquals("SAVE10", application.code());
        assertEquals(new BigDecimal("2.00"), application.discountAmount());
        assertEquals(new BigDecimal("18.00"), application.finalAmount());
    }

    @Test
    void capsAFixedDiscountAtTheOrderAmount() {
        promotion.setType(PromotionType.FIXED);
        promotion.setValue(new BigDecimal("50.00"));
        when(promotionRepository.findByCodeForUpdate("SAVE10")).thenReturn(Optional.of(promotion));

        PromotionApplication application = promotionService.apply(
                "SAVE10", new BigDecimal("20.00"), 1L, true);

        assertEquals(new BigDecimal("20.00"), application.discountAmount());
        assertEquals(new BigDecimal("0.00"), application.finalAmount());
    }

    @Test
    void rejectsAnInactivePromotion() {
        promotion.setActive(false);
        when(promotionRepository.findByCode("SAVE10")).thenReturn(Optional.of(promotion));

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> promotionService.apply("SAVE10", new BigDecimal("20.00"), 1L, false));
        assertEquals("promotion_inactive", exception.getMessage());
    }

    @Test
    void rejectsAPromotionOutsideItsWindow() {
        promotion.setValidFrom(LocalDateTime.now().plusDays(1));
        when(promotionRepository.findByCode("SAVE10")).thenReturn(Optional.of(promotion));

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> promotionService.apply("SAVE10", new BigDecimal("20.00"), 1L, false));
        assertEquals("promotion_not_started", exception.getMessage());
    }

    @Test
    void rejectsAnOrderBelowTheMinimum() {
        when(promotionRepository.findByCode("SAVE10")).thenReturn(Optional.of(promotion));

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> promotionService.apply("SAVE10", new BigDecimal("4.99"), 1L, false));
        assertEquals("promotion_minimum_not_met", exception.getMessage());
    }

    @Test
    void rejectsTheTotalRedemptionLimit() {
        promotion.setMaxRedemptions(5);
        when(promotionRepository.findByCodeForUpdate("SAVE10")).thenReturn(Optional.of(promotion));
        when(redemptionRepository.countByPromotionId(7L)).thenReturn(5L);

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> promotionService.apply("SAVE10", new BigDecimal("20.00"), 1L, true));
        assertEquals("promotion_redemption_limit_reached", exception.getMessage());
    }

    @Test
    void rejectsThePerUserRedemptionLimit() {
        promotion.setMaxRedemptionsPerUser(1);
        when(promotionRepository.findByCodeForUpdate("SAVE10")).thenReturn(Optional.of(promotion));
        when(redemptionRepository.countByPromotionIdAndUserId(7L, 1L)).thenReturn(1L);

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> promotionService.apply("SAVE10", new BigDecimal("20.00"), 1L, true));
        assertEquals("promotion_per_user_limit_reached", exception.getMessage());
    }

    @Test
    void rejectsAPercentageAboveOneHundredWhenCreating() {
        PromotionRequestDTO request = new PromotionRequestDTO();
        request.setCode("too-much");
        request.setType(PromotionType.PERCENTAGE);
        request.setValue(new BigDecimal("101.00"));

        InvalidInputException exception = assertThrows(InvalidInputException.class,
                () -> promotionService.create(request));
        assertEquals("promotion_percentage_invalid", exception.getMessage());
        verify(promotionRepository, never()).saveAndFlush(any(Promotion.class));
    }

    @Test
    void createsANormalizedPromotion() {
        PromotionRequestDTO request = new PromotionRequestDTO();
        request.setCode(" welcome10 ");
        request.setType(PromotionType.FIXED);
        request.setValue(new BigDecimal("3.50"));
        request.setMinimumOrderAmount(new BigDecimal("10.00"));
        request.setActive(true);
        when(promotionRepository.saveAndFlush(any(Promotion.class))).thenAnswer(invocation -> {
            Promotion saved = invocation.getArgument(0);
            saved.setId(11L);
            return saved;
        });

        assertEquals("WELCOME10", promotionService.create(request).getCode());
        verify(promotionRepository).saveAndFlush(any(Promotion.class));
    }
}
