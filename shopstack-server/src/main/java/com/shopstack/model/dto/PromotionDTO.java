package com.shopstack.model.dto;

import com.shopstack.utils.PromotionType;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Administrative view of a promotion.
 */
@Getter
@Setter
public class PromotionDTO {

    private Long id;
    private String code;
    private PromotionType type;
    private BigDecimal value;
    private BigDecimal minimumOrderAmount;
    private LocalDateTime validFrom;
    private LocalDateTime validUntil;
    private Integer maxRedemptions;
    private Integer maxRedemptionsPerUser;
    private boolean active;
    private LocalDateTime createdAt;
}
