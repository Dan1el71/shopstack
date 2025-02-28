import React from "react";
import { render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import * as ProductRequest from "../app/api/ProductRequest";
import MyProductsPage from "../app/components/pages/products/MyProductsPage";

import { Provider } from 'react-redux';
import configureStore from 'redux-mock-store';
import { Store } from "redux";
import "../app/utils/mockJsdom";

const paginated = (data: any[]) => ({
    data,
    currentPage: 0,
    totalPages: 1,
    totalItems: data.length,
    totalPrice: 0,
    pageSize: 5,
    hasNext: false,
    hasPrevious: false,
});

describe("My Products Page Tests", () => {
    const initialState = { jwt: { token: "jwtkey", refreshToken: "refresh123" }, username: { sub: "seller" }, info: { info: { roles: [{ id: 2, name: "SELLER" }], email: null }}, lang: { lang: "ENG" }, theme: { theme: "false" } };
    const mockStore = configureStore()
    let store: Store;

    const renderPage = () => render(
        <Provider store={store}>
            <MemoryRouter>
                <MyProductsPage />
            </MemoryRouter>
        </Provider>
    );

    it("Test Seller Products displayed", async () => {
        store = mockStore(initialState)

        const getSellerProducts = jest.spyOn(ProductRequest, 'getSellerProducts');
        getSellerProducts.mockReturnValue(Promise.resolve(paginated([
            { id: 1, "name": "Apple", "price": 2.5, "categories": [], "userId": 2 }
        ])) as any);
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());

        renderPage();

        await waitFor(() => {
            expect(screen.getAllByText("SHOPSTACK").length).toBeGreaterThan(0);
            expect(screen.getByTestId("footer")).toBeInTheDocument();
            expect(screen.getByText("Apple")).toBeInTheDocument();
            expect(screen.getByText("€2.50")).toBeInTheDocument();
        });
    });

    it("Test delete product", async () => {
        store = mockStore(initialState)

        const getSellerProducts = jest.spyOn(ProductRequest, 'getSellerProducts');
        getSellerProducts.mockReturnValue(Promise.resolve(paginated([
            { id: 1, "name": "Apple", "price": 2.5, "categories": [], "userId": 2 }
        ])) as any);
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());

        const deleteProduct = jest.spyOn(ProductRequest, 'deleteProduct');
        deleteProduct.mockReturnValue(Promise.resolve({ "status": 200, "message": "Product successfully deleted!" }));

        renderPage();

        await waitFor(() => {
            expect(screen.getByText("Apple")).toBeInTheDocument();
        });

        screen.getByTestId("delete-icon").click();

        const dialog = await screen.findByRole("dialog");
        within(dialog).getByRole("button", { name: "Delete" }).click();

        await waitFor(() => {
            expect(screen.getByText("The product has been deleted successfully!")).toBeInTheDocument();
        });
        expect(deleteProduct).toHaveBeenCalledWith(1);
    });
});
