import { refreshSession, authenticatedGet } from '../app/api/AuthInterceptor';
import { store, persistConfig } from '../store/store';
import { clearTokens, updateJwt } from '../app/slices/jwtSlice';
import fetchMock from 'jest-fetch-mock';

describe('Auth session handling', () => {
    beforeEach(() => {
        fetchMock.resetMocks();
        localStorage.clear();
        store.dispatch(clearTokens());
    });

    it('does not persist the JWT reducer in localStorage', () => {
        expect(persistConfig.blacklist).toContain('jwt');
    });

    it('rehydrates the access token from the HttpOnly refresh cookie', async () => {
        fetchMock.mockResponseOnce(JSON.stringify({ token: 'csrf-token' }));
        fetchMock.mockResponseOnce(JSON.stringify({ accessToken: 'access-from-cookie', refreshToken: null }));

        const restored = await refreshSession();

        expect(restored).toBe(true);
        expect(store.getState().jwt.token).toBe('access-from-cookie');
        expect(store.getState().jwt.ready).toBe(true);
        expect(localStorage.getItem('persist:counter')).toBeNull();

        const [csrfCall, refreshCall] = fetchMock.mock.calls;
        expect(String(csrfCall[0])).toContain('/api/auth/csrf');
        expect(String(refreshCall[0])).toContain('/api/auth/refresh');
        expect(refreshCall[1]).toMatchObject({ method: 'POST', credentials: 'include' });
    });

    it('marks auth ready without a token when there is no refresh cookie', async () => {
        fetchMock.mockResponseOnce(JSON.stringify({ token: 'csrf-token' }));
        fetchMock.mockResponseOnce('', { status: 401 });

        const restored = await refreshSession();

        expect(restored).toBe(false);
        expect(store.getState().jwt.token).toBe('');
        expect(store.getState().jwt.ready).toBe(true);
    });

    it('refreshes on 401 and retries with the in-memory access token', async () => {
        store.dispatch(updateJwt('expired-token'));

        fetchMock.mockResponseOnce('', { status: 401 });
        fetchMock.mockResponseOnce(JSON.stringify({ token: 'csrf-token' }));
        fetchMock.mockResponseOnce(JSON.stringify({ accessToken: 'fresh-token', refreshToken: null }));
        fetchMock.mockResponseOnce(JSON.stringify({ data: [] }), { status: 200 });

        const response = await authenticatedGet('http://localhost/api/order/my-orders');

        expect(response.status).toBe(200);
        expect(store.getState().jwt.token).toBe('fresh-token');
        expect(fetchMock.mock.calls).toHaveLength(4);

        const retryCall = fetchMock.mock.calls[3];
        const retryHeaders = retryCall[1]?.headers as Record<string, string>;
        expect(retryHeaders.Authorization).toBe('Bearer fresh-token');
    });
});
