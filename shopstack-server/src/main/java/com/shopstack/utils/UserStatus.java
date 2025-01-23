package com.shopstack.utils;

/**
 * Account status. A disabled account cannot sign in and every access token
 * issued before the change is rejected by the JWT filter.
 */
public enum UserStatus {
    ACTIVE,
    DISABLED
}
