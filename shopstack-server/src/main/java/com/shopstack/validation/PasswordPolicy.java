package com.shopstack.validation;

/**
 * Central password policy for credentials created or changed by a user.
 *
 * <p>Registration, password change and any future reset flow must validate the
 * same rule on the server. The storefront mirrors it as a hint, but the server
 * remains the authority.</p>
 */
public final class PasswordPolicy {

    /**
     * Minimum password length in characters.
     */
    public static final int MIN_LENGTH = 12;

    /**
     * Maximum accepted password length, matching the database column.
     */
    public static final int MAX_LENGTH = 255;

    /**
     * At least one lowercase letter, one uppercase letter, one digit and one
     * non-alphanumeric, non-whitespace symbol; 12 to 255 characters.
     */
    public static final String PASSWORD_REGEX =
            "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s]).{12,255}$";

    private PasswordPolicy() {
    }

    /**
     * Returns whether a password satisfies the policy.
     *
     * @param password raw password.
     * @return true when the password meets length and complexity requirements.
     */
    public static boolean isValid(String password) {
        return password != null && password.matches(PASSWORD_REGEX);
    }
}
