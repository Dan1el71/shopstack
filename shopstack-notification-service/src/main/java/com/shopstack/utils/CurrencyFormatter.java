package com.shopstack.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Locale;

/**
 * Renders monetary amounts for notification e-mails using the currency carried by
 * the event, never a hard-coded symbol.
 */
public final class CurrencyFormatter {

    private CurrencyFormatter() {
    }

    /**
     * Formats an amount as, for example, {@code €49.99}.
     *
     * @param amount   event amount.
     * @param currency ISO 4217 code; defaults to EUR when absent or unknown.
     * @return display value with two decimals.
     */
    public static String format(Object amount, Object currency) {
        BigDecimal value = toBigDecimal(amount).setScale(2, RoundingMode.HALF_UP);
        String code = currency == null || currency.toString().isBlank()
                ? "EUR"
                : currency.toString().trim().toUpperCase(Locale.ROOT);
        String symbol;
        try {
            symbol = Currency.getInstance(code).getSymbol(Locale.ENGLISH);
        } catch (IllegalArgumentException exception) {
            symbol = code + " ";
        }
        return symbol + value.toPlainString();
    }

    private static BigDecimal toBigDecimal(Object amount) {
        if (amount == null) {
            return BigDecimal.ZERO;
        }
        if (amount instanceof BigDecimal decimal) {
            return decimal;
        }
        if (amount instanceof Number number) {
            return BigDecimal.valueOf(number.doubleValue());
        }
        return new BigDecimal(amount.toString());
    }
}
