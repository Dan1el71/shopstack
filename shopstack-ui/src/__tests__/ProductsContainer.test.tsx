import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import ProductsContainer from "../app/components/pages/products/ProductsContainer";
import * as ProductRequest from "../app/api/ProductRequest";
import { SnackbarProvider } from "../app/components/SnackbarProvider";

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
    pageSize: 8,
    hasNext: false,
    hasPrevious: false,
});

describe("Products Container Tests", () => {
    const userState = { jwt: { token: "jwtkey", refreshToken: "refresh123" }, username: { sub: "user" }, info: { info: { roles: [{ id: 1, name: "USER" }], email: null }}, lang: { lang: "ENG" }, theme: { theme: "false" } };
    const sellerState = { jwt: { token: "jwtkey", refreshToken: "refresh123" }, username: { sub: "user" }, info: { info: { roles: [{ id: 2, name: "SELLER" }], email: null }}, lang: { lang: "ENG" }, theme: { theme: "false" } };
    const mockStore = configureStore()
    let store: Store;

    const renderContainer = (state: any) => render(
        <Provider store={store}>
            <SnackbarProvider>
                <MemoryRouter>
                    <ProductsContainer />
                </MemoryRouter>
            </SnackbarProvider>
        </Provider>
    );

    it("Test Products displayed", async () => {
        store = mockStore(userState)

        const getAllProductsMock = jest.spyOn(ProductRequest, 'getProducts');
        getAllProductsMock.mockReturnValue(Promise.resolve(paginated([
            { id: 1, "name": "Apple", "price": 2.5, "categories": [], "userId": 2 }
        ])) as any);
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());

        renderContainer(userState);

        await waitFor(() => {
            expect(screen.getAllByText("SHOPSTACK").length).toBeGreaterThan(0);
            expect(screen.getByTestId("footer")).toBeInTheDocument();
            expect(screen.getByText("Apple")).toBeInTheDocument();
            expect(screen.getByText("€2.50")).toBeInTheDocument();
            expect(screen.getByLabelText("Add to cart")).toBeInTheDocument();
        });
    });

    it("Test add product to cart", async () => {
        store = mockStore(userState)

        const getAllProductsMock = jest.spyOn(ProductRequest, 'getProducts');
        getAllProductsMock.mockReturnValue(Promise.resolve(paginated([
            { id: 1, "name": "Apple", "price": 2.5, "categories": [], "userId": 2 }
        ])) as any);
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());

        const addProductToCart = jest.spyOn(ProductRequest, "addProductToCart");
        addProductToCart.mockReturnValue(Promise.resolve({ "status": 200, "message": "Product successfully added to the cart!" }));

        renderContainer(userState);

        await waitFor(() => {
            expect(screen.getByText("Apple")).toBeInTheDocument();
        });

        screen.getByLabelText("Add to cart").click();

        await waitFor(() => {
            expect(screen.getByText("The product has been successfully added to the cart!")).toBeInTheDocument();
        });
    });

    it("Test no add product to the cart button as Seller", async () => {
        store = mockStore(sellerState)

        const getAllProductsMock = jest.spyOn(ProductRequest, 'getProducts');
        getAllProductsMock.mockReturnValue(Promise.resolve(paginated([
            { id: 1, "name": "Apple", "price": 2.5, "categories": [], "userId": 2 }
        ])) as any);
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());

        renderContainer(sellerState);

        await waitFor(() => {
            expect(screen.getByText("Apple")).toBeInTheDocument();
            expect(screen.queryByLabelText("Add to cart")).not.toBeInTheDocument();
        });
    });
});
