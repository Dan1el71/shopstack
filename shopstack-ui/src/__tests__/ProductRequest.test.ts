import { addProductToCart } from '../app/api/ProductRequest';
import * as AuthInterceptor from '../app/api/AuthInterceptor';

jest.mock('../app/api/AuthInterceptor');

const mockAuthenticatedPost = AuthInterceptor.authenticatedPost as jest.MockedFunction<typeof AuthInterceptor.authenticatedPost>;
const mockAuthenticatedGet = AuthInterceptor.authenticatedGet as jest.MockedFunction<typeof AuthInterceptor.authenticatedGet>;

describe('ProductRequest', () => {
    beforeEach(() => {
        jest.clearAllMocks();
    });

    it('adds a product to the cart with POST, not GET', async () => {
        const mockResponse = {
            ok: true,
            json: jest.fn().mockResolvedValue({ status: 200, message: 'product_added_to_cart_successfully' })
        } as any;
        mockAuthenticatedPost.mockResolvedValue(mockResponse);

        const result = await addProductToCart(3, 2);

        expect(mockAuthenticatedPost).toHaveBeenCalledWith(
            expect.stringContaining('/api/product/3/add?quantity=2')
        );
        expect(mockAuthenticatedGet).not.toHaveBeenCalled();
        expect(result.status).toBe(200);
    });
});
