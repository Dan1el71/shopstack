import { API_BASE_URL } from "../../env-config";

/**
 * API Request to register a new user.
 * @param role User's role.
 * @param email User's email.
 * @param username User's username.
 * @param password User's password.
 * @returns Response.
 */
export const register = async (role: string, email: string, username: string, password: string) => {
    const registerDTO = {
        role,
        email,
        username,
        password
    }

    const response = await fetch(`${API_BASE_URL}/api/auth/register`, {
        method: 'POST',
        body: JSON.stringify(registerDTO),
        headers: { 'Content-Type': 'application/json' }
    })

    return response.json();
}

/**
 * API Request to login a user.
 * @param username User's username.
 * @param password User's password.
 * @returns Response.
 */
export const login = async (username: string, password: string) => {
    const loginDTO = {
        username,
        password
    }

    const response = await fetch(`${API_BASE_URL}/api/auth/login`, {
        method: 'POST',
        body: JSON.stringify(loginDTO),
        headers: { 'Content-Type': 'application/json' },
        credentials: 'include'
    })

    return response.json();
}

/**
 * API Request to obtain a CSRF token for cookie-protected endpoints.
 * @returns Token value or an empty string when it could not be obtained.
 */
export const getCsrfToken = async (): Promise<string> => {
    const response = await fetch(`${API_BASE_URL}/api/auth/csrf`, {
        method: 'GET',
        credentials: 'include'
    });

    if (!response.ok) {
        return "";
    }

    const data = await response.json();
    return data.token ?? "";
}

/**
 * API Request to refresh access token. The refresh token travels only in the
 * HttpOnly cookie, never in JavaScript-accessible storage.
 * @returns Response with a new access token, or an empty object when it failed.
 */
export const refreshAccessToken = async () => {
    const csrfToken = await getCsrfToken();
    const response = await fetch(`${API_BASE_URL}/api/auth/refresh`, {
        method: 'POST',
        headers: {
            'Content-Type': 'application/json',
            'X-XSRF-TOKEN': csrfToken
        },
        credentials: 'include'
    })

    if (!response.ok) {
        return {};
    }

    return response.json();
}

/**
 * API Request to logout a user.
 * @param token The JWT Token.
 * @returns Response.
 */
export const logout = async (token: string) => {
    const csrfToken = await getCsrfToken();
    const response = await fetch(`${API_BASE_URL}/api/auth/logout`, {
        method: 'POST',
        headers: { 
            'Content-Type': 'application/json',
            'Authorization': `Bearer ${token}`,
            'X-XSRF-TOKEN': csrfToken
        },
        credentials: 'include'
    })

    return response.json();
}