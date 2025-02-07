package com.shopstack.utils;

/**
 * Kind of discount a promotion grants.
 */
public enum PromotionType {

    /**
     * A percentage of the order amount. Values above 100 are rejected.
     */
    PERCENTAGE,

    /**
     * A fixed amount in euro, capped at the order amount.
     */
    FIXED
}
