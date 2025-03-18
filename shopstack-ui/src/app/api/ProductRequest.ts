import { API_BASE_URL } from "../../env-config";
import { Category } from "../components/pages/products/AddProductPage";
import { authenticatedGet, authenticatedPost, authenticatedPut, authenticatedDelete } from "./AuthInterceptor";

export const getProducts = async (page = 0, size = 10) => {
    const response = await authenticatedGet(`${API_BASE_URL}/api/product?page=${page}&size=${size}`);

    if (!response.ok) {
        return response;
    }

    return response.json();
};

export const getProduct = async (id: number) => {
    const response = await authenticatedGet(`${API_BASE_URL}/api/product/${id}`);

    return response.json();
}

export const addProductToCart = async (id: number, quantity: number) => {
    const response = await authenticatedPost(`${API_BASE_URL}/api/product/${id}/add?quantity=${quantity}`);

    return response.json();
}

export const addProduct = async (name: string, categories: Category[], price: number, description: string) => {
    const productDTO = {
        name,
        price,
        categories,
        description
    }

    const response = await authenticatedPost(`${API_BASE_URL}/api/product`, productDTO);

    return response.json();
}

export const getSellerProducts = async (username: string, page = 0, size = 5) => {
    const response = await authenticatedGet(`${API_BASE_URL}/api/product/seller/${username}?page=${page}&size=${size}`);

    if (!response.ok) {
        return response;
    }

    return response.json();
};

export const deleteProduct = async (id: number) => {
    const response = await authenticatedDelete(`${API_BASE_URL}/api/product/${id}`);

    return response.json();
}

/**
 * API Request to get product's photo.
 * @param id Product's id.
 * @returns Response Blob.
 */
export const getProductPhoto = async (id: number) => {
    const response = await fetch(`${API_BASE_URL}/api/product/${id}/photo`, {})

    return response.blob();
}

export const setProductPhoto = async (id: number, photo: File | null) => {
    const formData = new FormData();
    formData.append("photo", photo ?? "");

    const response = await authenticatedPost(`${API_BASE_URL}/api/product/${id}/photo`, formData);

    return response.json();
}

export const updateProduct = async (id: number, name: string, categories: Category[], price: number, description: string) => {
    const productDTO = {
        name,
        price,
        categories,
        description
    }

    const response = await authenticatedPut(`${API_BASE_URL}/api/product/${id}`, productDTO);

    return response.json();
}

export const searchProducts = async (query: string, page = 0, size = 10) => {
    const response = await authenticatedGet(`${API_BASE_URL}/api/product/search?query=${encodeURIComponent(query)}&page=${page}&size=${size}`);

    if (!response.ok) {
        return response;
    }

    return response.json();
};