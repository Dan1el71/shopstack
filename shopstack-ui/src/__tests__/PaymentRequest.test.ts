import { processPayment, PaymentRequest } from '../app/api/PaymentRequest';
import * as AuthInterceptor from '../app/api/AuthInterceptor';

jest.mock('../app/api/AuthInterceptor');

const mockAuthenticatedPost = AuthInterceptor.authenticatedPost as jest.MockedFunction<typeof AuthInterceptor.authenticatedPost>;

describe('PaymentRequest', () => {
    beforeEach(() => {
        jest.clearAllMocks();
        sessionStorage.clear();
    });

    describe('processPayment', () => {
        it('processes payment successfully', async () => {
            const orderId = 1;
            const paymentData: PaymentRequest = {
                orderId: 1,
                amount: 99.99,
                stripeToken: 'tok_visa'
            };

            const mockResponse = {
                ok: true,
                json: jest.fn().mockResolvedValue({ 
                    success: true,
                    paymentId: 100
                })
            } as any;

            mockAuthenticatedPost.mockResolvedValue(mockResponse);

            const result = await processPayment(orderId, paymentData);

            expect(mockAuthenticatedPost).toHaveBeenCalledWith(
                expect.stringContaining('/api/payment/1'),
                paymentData,
                { headers: { "Idempotency-Key": expect.any(String) } }
            );
            expect(result).toEqual({ success: true, paymentId: 100 });
        });

        it('handles payment failure', async () => {
            const orderId = 1;
            const paymentData: PaymentRequest = {
                orderId: 1,
                amount: 99.99,
                stripeToken: 'tok_chargeDeclined'
            };

            const mockResponse = {
                ok: false,
                status: 402
            } as any;

            mockAuthenticatedPost.mockResolvedValue(mockResponse);

            const result = await processPayment(orderId, paymentData);

            expect(result.ok).toBe(false);
            expect(result.status).toBe(402);
            const firstKey = mockAuthenticatedPost.mock.calls[0][2]?.headers as Record<string, string>;

            await processPayment(orderId, paymentData);

            const retryKey = mockAuthenticatedPost.mock.calls[1][2]?.headers as Record<string, string>;
            expect(retryKey["Idempotency-Key"]).not.toBe(firstKey["Idempotency-Key"]);
            expect(sessionStorage.getItem(`payment-idempotency:${orderId}`)).toBeNull();
        });

        it('keeps the key while the request is in flight and clears it on success', async () => {
            const orderId = 2;
            const paymentData: PaymentRequest = {
                orderId,
                amount: 10,
                stripeToken: 'tok_visa'
            };

            mockAuthenticatedPost.mockImplementation(async () => {
                expect(sessionStorage.getItem(`payment-idempotency:${orderId}`)).not.toBeNull();
                return { ok: true, status: 200, json: jest.fn().mockResolvedValue({}) } as any;
            });

            await processPayment(orderId, paymentData);

            expect(sessionStorage.getItem(`payment-idempotency:${orderId}`)).toBeNull();
        });
    });
});
