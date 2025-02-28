import { store } from "../../store/store";
import { updateJwt, clearTokens, markAuthReady } from "../slices/jwtSlice";
import { refreshAccessToken } from "./AuthRequest";

let isRefreshing = false;
let refreshPromise: Promise<string | null> | null = null;
let failedQueue: Array<{ resolve: (value?: unknown) => void; reject: (reason?: any) => void }> = [];

const processQueue = (error: any = null) => {
    failedQueue.forEach((prom) => {
        if (error) {
            prom.reject(error);
        } else {
            prom.resolve();
        }
    });

    failedQueue = [];
};

const redirectToLogin = () => {
    if (window.location.hash !== "#/login") {
        window.location.hash = "#/login";
    }
};

/**
 * Exchanges the HttpOnly refresh cookie for a new in-memory access token.
 * The access token is never written to localStorage.
 *
 * @returns The new access token, or null when the refresh failed.
 */
const requestNewAccessToken = (): Promise<string | null> => {
    // Deduplicate concurrent refreshes (React StrictMode mounts the effect twice
    // in development, and two rotations of the same cookie would look like reuse).
    if (refreshPromise) {
        return refreshPromise;
    }

    const tokenBeforeRefresh = store.getState().jwt.token;

    refreshPromise = (async () => {
        const refreshResponse = await refreshAccessToken();

        // A login could have completed while the refresh was in flight. Never let a
        // stale cookie response replace a newer access token.
        if (store.getState().jwt.token !== tokenBeforeRefresh) {
            return store.getState().jwt.token || null;
        }

        if (refreshResponse?.accessToken) {
            store.dispatch(updateJwt(refreshResponse.accessToken));
            return refreshResponse.accessToken;
        }

        store.dispatch(clearTokens());
        return null;
    })().finally(() => {
        refreshPromise = null;
    });

    return refreshPromise;
};

/**
 * Rehydrates the session at application startup. It relies solely on the
 * HttpOnly refresh cookie and marks the auth state as ready even when there is
 * no active session, so the router can stop waiting.
 *
 * @returns true when an access token was obtained.
 */
export const refreshSession = async (): Promise<boolean> => {
    try {
        return (await requestNewAccessToken()) !== null;
    } catch (error) {
        store.dispatch(clearTokens());
        return false;
    } finally {
        store.dispatch(markAuthReady());
    }
};

/**
 * Enhanced fetch wrapper that automatically refreshes tokens on 401 responses.
 * @param url The URL to fetch.
 * @param options The fetch options.
 * @returns Promise with the response.
 */
export const authenticatedFetch = async (url: string, options: RequestInit = {}): Promise<Response> => {
    const token = store.getState().jwt.token;

    // Ensure headers object exists
    if (!options.headers) {
        options.headers = {};
    }

    // Add authorization header if token exists
    if (token) {
        options.headers = {
            ...options.headers,
            Authorization: `Bearer ${token}`,
        };
    }

    // Always include credentials for cookies
    options.credentials = 'include';

    // Make the initial request
    let response = await fetch(url, options);

    // If 401 (Unauthorized), try to refresh using the HttpOnly cookie.
    if (response.status === 401) {
        if (isRefreshing) {
            // Wait for the current refresh to complete
            return new Promise((resolve, reject) => {
                failedQueue.push({ resolve, reject });
            })
                .then(() => {
                    // Retry the original request with new token
                    const newToken = store.getState().jwt.token;

                    if (options.headers) {
                        options.headers = {
                            ...options.headers,
                            Authorization: `Bearer ${newToken}`,
                        };
                    }

                    return fetch(url, options);
                })
                .catch((err) => {
                    return Promise.reject(err);
                });
        }

        isRefreshing = true;

        try {
            const newToken = await requestNewAccessToken();

            if (newToken) {
                // Process queued requests
                processQueue();

                // Retry the original request with new token
                if (options.headers) {
                    options.headers = {
                        ...options.headers,
                        Authorization: `Bearer ${newToken}`,
                    };
                }

                response = await fetch(url, options);
            } else {
                // Refresh failed, clear tokens and redirect to login
                processQueue(new Error("Token refresh failed"));
                redirectToLogin();
            }
        } catch (error) {
            // Refresh failed, clear tokens and redirect to login
            processQueue(error);
            store.dispatch(clearTokens());
            redirectToLogin();
            throw error;
        } finally {
            isRefreshing = false;
        }
    }

    return response;
};

/**
 * Helper function to make authenticated GET requests.
 * @param url The URL to fetch.
 * @param options Additional fetch options.
 * @returns Promise with the response.
 */
export const authenticatedGet = async (url: string, options: RequestInit = {}): Promise<Response> => {
    return authenticatedFetch(url, {
        ...options,
        method: "GET",
    });
};

/**
 * Helper function to make authenticated POST requests.
 * @param url The URL to fetch.
 * @param body The request body.
 * @param options Additional fetch options.
 * @returns Promise with the response.
 */
export const authenticatedPost = async (url: string, body?: any, options: RequestInit = {}): Promise<Response> => {
    const isFormData = body instanceof FormData;

    return authenticatedFetch(url, {
        ...options,
        method: "POST",
        body: isFormData ? body : (body ? JSON.stringify(body) : undefined),
        headers: isFormData ? (options.headers || {}) : {
            "Content-Type": "application/json",
            ...(options.headers || {}),
        },
    });
};

/**
 * Helper function to make authenticated DELETE requests.
 * @param url The URL to fetch.
 * @param options Additional fetch options.
 * @returns Promise with the response.
 */
export const authenticatedDelete = async (url: string, options: RequestInit = {}): Promise<Response> => {
    return authenticatedFetch(url, {
        ...options,
        method: "DELETE",
    });
};

/**
 * Helper function to make authenticated PUT requests.
 * @param url The URL to fetch.
 * @param body The request body.
 * @param options Additional fetch options.
 * @returns Promise with the response.
 */
export const authenticatedPut = async (url: string, body?: any, options: RequestInit = {}): Promise<Response> => {
    return authenticatedFetch(url, {
        ...options,
        method: "PUT",
        body: body ? JSON.stringify(body) : undefined,
        headers: {
            "Content-Type": "application/json",
            ...(options.headers || {}),
        },
    });
};
