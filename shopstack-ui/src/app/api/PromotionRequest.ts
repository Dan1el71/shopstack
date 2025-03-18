import { API_BASE_URL } from "../../env-config";
import { authenticatedPost } from "./AuthInterceptor";

/**
 * Checkout-accurate coupon quote. The server reads the current cart and prices
 * the discount; the client never sends an amount.
 */
export interface PromotionQuote {
  code: string;
  subtotalAmount: number;
  taxAmount: number;
  discountAmount: number;
  totalAmount: number;
  currency?: string;
}

export const quotePromotion = async (code: string): Promise<PromotionQuote | Response> => {
  const response = await authenticatedPost(
    `${API_BASE_URL}/api/promotions/quote`,
    { code }
  );

  if (!response.ok) {
    return response;
  }

  return response.json();
};
