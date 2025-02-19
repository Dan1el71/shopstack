import { API_BASE_URL } from "../../env-config";
import { authenticatedPost, authenticatedGet } from "./AuthInterceptor";

export interface CreateOrderItem {
  productId: number;
  quantity: number;
}

/**
 * Checkout request. Amounts and status are server-side only.
 */
export interface CreateOrderRequest {
  items?: CreateOrderItem[];
  promotionCode?: string;
}

export interface OrderResponse {
  id: number;
  status: string;
}

export interface OrderWithPayment {
    orderId: number;
    subtotalAmount?: number;
    taxAmount?: number;
    totalAmount: number;
    promotionCode?: string;
    discountAmount?: number;
    currency?: string;
    orderStatus: string;
    createdAt: string;
    paymentId: number;
    paymentAmount: number;
    paymentCurrency?: string;
    paymentStatus: string;
    paymentCreatedAt: string;
}

export interface PaginatedOrderResponse {
    data: OrderWithPayment[];
    currentPage: number;
    totalPages: number;
    totalItems: number;
    pageSize: number;
    hasNext: boolean;
    hasPrevious: boolean;
}

/**
 * Creates an order idempotently. The key lives in sessionStorage until the
 * creation succeeds, so a double click or a network retry reuses the same key
 * and the server returns the original order instead of reserving stock twice.
 */
export const createOrder = async (orderData: CreateOrderRequest): Promise<OrderResponse | any> => {
    const storageKey = "order-idempotency:checkout";
    let idempotencyKey = sessionStorage.getItem(storageKey);
    if (!idempotencyKey) {
        idempotencyKey = typeof crypto.randomUUID === "function"
            ? crypto.randomUUID()
            : `${Date.now()}-${Math.random().toString(36).slice(2)}`;
        sessionStorage.setItem(storageKey, idempotencyKey);
    }

    const response = await authenticatedPost(
        `${API_BASE_URL}/api/order`,
        orderData,
        { headers: { "Idempotency-Key": idempotencyKey } }
    );

    if (!response.ok) {
        return response;
    }

    sessionStorage.removeItem(storageKey);
    return response.json();
};

export const getUserOrders = async (page: number = 0, size: number = 10): Promise<PaginatedOrderResponse | Response> => {
    const response = await authenticatedGet(`${API_BASE_URL}/api/order/my-orders?page=${page}&size=${size}`);

    if (!response.ok) {
        return response;
    }

    return await response.json();
}

/**
 * Loads one order with its latest payment. Checkout uses it to wait for the
 * authoritative Stripe result instead of treating the event submission as a
 * successful payment.
 */
export const getOrder = async (orderId: number): Promise<OrderWithPayment | Response> => {
    const response = await authenticatedGet(`${API_BASE_URL}/api/order/${orderId}`);

    if (!response.ok) {
        return response;
    }

    return await response.json();
}
