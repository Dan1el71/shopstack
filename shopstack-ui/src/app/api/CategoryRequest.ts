import { API_BASE_URL } from "../../env-config";
import { authenticatedGet } from "./AuthInterceptor";

export const getCategories = async () => {
    const response = await authenticatedGet(`${API_BASE_URL}/api/categories`);

    return response.json();
}