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

export const createOrder = async (orderData: CreateOrderRequest): Promise<OrderResponse | any> => {
    const response = await authenticatedPost(`${API_BASE_URL}/api/order`, orderData);

    if (!response.ok) {
        return response;
    }

    return response.json();
};

export const getUserOrders = async (page: number = 0, size: number = 10): Promise<PaginatedOrderResponse | Response> => {
    const response = await authenticatedGet(`${API_BASE_URL}/api/order/my-orders?page=${page}&size=${size}`);

    if (!response.ok) {
        return response;
    }

    return await response.json();
}
