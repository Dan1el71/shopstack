import { getOrder, OrderWithPayment } from '../api/OrderRequest';

export type PaymentOutcome = 'SUCCEEDED' | 'FAILED' | 'CANCELLED' | 'PENDING';

export interface PaymentConfirmationOptions {
    intervalMs?: number;
    timeoutMs?: number;
    getOrderFn?: (orderId: number) => Promise<OrderWithPayment | Response>;
}

const sleep = (ms: number) => new Promise(resolve => setTimeout(resolve, ms));

/**
 * Classifies the server's order/payment state. The order is created before the
 * payment is submitted, so PENDING is the normal state while Stripe confirms.
 */
export const classifyPayment = (order: OrderWithPayment): PaymentOutcome => {
    const orderStatus = (order.orderStatus || '').toUpperCase();
    const paymentStatus = (order.paymentStatus || '').toUpperCase();

    if ((orderStatus === 'PAID' || orderStatus === 'FULFILLED') && paymentStatus === 'SUCCEEDED') {
        return 'SUCCEEDED';
    }
    if (orderStatus === 'CANCELLED') {
        return 'CANCELLED';
    }
    if (orderStatus === 'PAYMENT_FAILED' || paymentStatus === 'FAILED') {
        return 'FAILED';
    }
    return 'PENDING';
};

/**
 * Polls one order until Stripe confirms success or failure, or the timeout is
 * reached. It never treats the HTTP 200 from "payment requested" as success.
 *
 * @param orderId order to follow.
 * @param options polling interval, timeout and injectable loader for tests.
 * @returns the final outcome; PENDING means the confirmation timed out.
 */
export const waitForPaymentConfirmation = async (
    orderId: number,
    options: PaymentConfirmationOptions = {}
): Promise<PaymentOutcome> => {
    const intervalMs = options.intervalMs ?? 3000;
    const timeoutMs = options.timeoutMs ?? 90000;
    const loader = options.getOrderFn ?? getOrder;
    const deadline = Date.now() + timeoutMs;

    while (Date.now() <= deadline) {
        const response = await loader(orderId);
        // Structural check instead of `instanceof Response`: the helper is also
        // used from tests and non-browser runtimes where the global may not exist.
        if (response && typeof (response as Response).ok === 'boolean') {
            if ((response as Response).ok) {
                const outcome = classifyPayment(response as unknown as OrderWithPayment);
                if (outcome !== 'PENDING') {
                    return outcome;
                }
            }
        } else {
            const outcome = classifyPayment(response as OrderWithPayment);
            if (outcome !== 'PENDING') {
                return outcome;
            }
        }
        if (Date.now() + intervalMs > deadline) {
            break;
        }
        await sleep(intervalMs);
    }
    return 'PENDING';
};
