import { API_BASE_URL } from "../../env-config";
import { authenticatedGet, authenticatedPost, authenticatedPut } from "./AuthInterceptor";

/**
 * API Request to get user's information.
 * @param username The user's username.
 * @returns Response.
 */
export const getUserInfo = async (username: string) => {
    const response = await fetch(`${API_BASE_URL}/api/user/${username}`, {
        headers: { 'Content-Type': 'application/json' }
    })

    return response.json();
}

export const getUserPhoto = async (username: string) => {
    const response = await authenticatedGet(`${API_BASE_URL}/api/user/${username}/photo`);

    return response.blob();
}

export const setUserPhoto = async (username: string, photo: File | null) => {
    const formData = new FormData();
    formData.append("photo", photo ?? "");

    const response = await authenticatedPost(`${API_BASE_URL}/api/user/${username}/photo`, formData);

    return response.json();
}

export const updateUser = async (username: string, email: string) => {
    const userDTO = {
        email
    };

    const response = await authenticatedPut(`${API_BASE_URL}/api/user/${username}`, userDTO);

    return response.json();
}