/**
 * Formats a monetary amount for display. Shopstack uses EUR end to end; the
 * currency and locale parameters exist for formatting only, never for charging.
 *
 * @param amount amount to format.
 * @param currency ISO 4217 code, EUR by default.
 * @param locale BCP 47 locale, en-IE by default (European English).
 * @returns formatted amount, for example "€49.99".
 */
export const formatCurrency = (
    amount: number | string | null | undefined,
    currency: string = "EUR",
    locale: string = "en-IE"
): string => {
    const value = typeof amount === "string" ? Number.parseFloat(amount) : Number(amount ?? 0);
    const safeValue = Number.isFinite(value) ? value : 0;

    try {
        return new Intl.NumberFormat(locale, {
            style: "currency",
            currency,
            minimumFractionDigits: 2,
            maximumFractionDigits: 2,
        }).format(safeValue);
    } catch (error) {
        return `${safeValue.toFixed(2)} ${currency}`;
    }
};

export default formatCurrency;
