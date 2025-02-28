import { formatCurrency } from "../app/utils/Currency";

describe("Currency formatting", () => {
    it("formats euro amounts with the en-IE locale", () => {
        expect(formatCurrency(2.5)).toBe("€2.50");
        expect(formatCurrency("49.99")).toBe("€49.99");
        expect(formatCurrency(0)).toBe("€0.00");
    });

    it("falls back to zero for empty or invalid values", () => {
        expect(formatCurrency(null)).toBe("€0.00");
        expect(formatCurrency(undefined)).toBe("€0.00");
        expect(formatCurrency("not-a-number")).toBe("€0.00");
    });
});
