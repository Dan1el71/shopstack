import { classifyPayment, waitForPaymentConfirmation } from '../app/utils/PaymentConfirmation';
import { OrderWithPayment } from '../app/api/OrderRequest';

const order = (overrides: Partial<OrderWithPayment>): OrderWithPayment => ({
    orderId: 1,
    totalAmount: 10,
    orderStatus: 'PAYMENT_PENDING',
    paymentStatus: 'PENDING',
    createdAt: '2026-11-25T10:00:00Z',
    paymentId: 1,
    paymentAmount: 10,
    paymentCreatedAt: '2026-11-25T10:00:00Z',
    ...overrides,
});

describe('Payment confirmation', () => {
    afterEach(() => {
        jest.useRealTimers();
    });

    it('classifies a paid order with a succeeded payment as success', () => {
        expect(classifyPayment(order({ orderStatus: 'PAID', paymentStatus: 'SUCCEEDED' })))
            .toBe('SUCCEEDED');
    });

    it('does not treat a pending payment as success', () => {
        expect(classifyPayment(order({ orderStatus: 'PAYMENT_PENDING', paymentStatus: 'PENDING' })))
            .toBe('PENDING');
    });

    it('classifies failed and cancelled orders', () => {
        expect(classifyPayment(order({ orderStatus: 'PAYMENT_FAILED', paymentStatus: 'FAILED' })))
            .toBe('FAILED');
        expect(classifyPayment(order({ orderStatus: 'CANCELLED' }))).toBe('CANCELLED');
    });

    it('polls until Stripe confirms success', async () => {
        jest.useFakeTimers();
        const responses = [
            order({ orderStatus: 'PAYMENT_PENDING', paymentStatus: 'PENDING' }),
            order({ orderStatus: 'PAID', paymentStatus: 'SUCCEEDED' }),
        ];
        const loader = jest.fn().mockResolvedValueOnce(responses[0]).mockResolvedValueOnce(responses[1]);

        const confirmation = waitForPaymentConfirmation(7, {
            intervalMs: 1000,
            timeoutMs: 10000,
            getOrderFn: loader,
        });

        await jest.advanceTimersByTimeAsync(0);
        expect(loader).toHaveBeenCalledTimes(1);

        await jest.advanceTimersByTimeAsync(1000);

        await expect(confirmation).resolves.toBe('SUCCEEDED');
        expect(loader).toHaveBeenCalledTimes(2);
    });

    it('returns PENDING when the confirmation times out', async () => {
        jest.useFakeTimers();
        const loader = jest.fn().mockResolvedValue(order({}));

        const confirmation = waitForPaymentConfirmation(7, {
            intervalMs: 1000,
            timeoutMs: 2500,
            getOrderFn: loader,
        });

        await jest.advanceTimersByTimeAsync(5000);

        await expect(confirmation).resolves.toBe('PENDING');
        expect(loader.mock.calls.length).toBeGreaterThan(0);
    });
});
