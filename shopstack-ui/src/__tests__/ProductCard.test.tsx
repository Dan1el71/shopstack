import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import * as ProductRequest from "../app/api/ProductRequest";
import { SnackbarProvider } from "../app/components/SnackbarProvider";

import { Provider } from 'react-redux';
import configureStore from 'redux-mock-store';
import { Store } from "redux";
import "../app/utils/mockJsdom";
import ProductCard from "../app/components/pages/products/ProductCard";

describe("Product Card Tests", () => {
    const initialState = { jwt: { token: "jwtkey", refreshToken: "refresh123" }, username: { sub: "user" }, info: { info: { roles: [{ id: 1, name: "USER" }], email: null } }, lang: { lang: "ENG" } };
    const mockStore = configureStore()
    let store: Store;

    const renderCard = () => render(
        <Provider store={store}>
            <SnackbarProvider>
                <MemoryRouter>
                    <ProductCard id={1} title="Apple" price="2.5" categories={[]} description={""} key={1} />
                </MemoryRouter>
            </SnackbarProvider>
        </Provider>
    );

    beforeEach(() => {
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());
    });

    it("Product Card displayed", async () => {
        store = mockStore(initialState)

        renderCard();

        await waitFor(() => {
            expect(screen.getByText("Apple")).toBeInTheDocument();
            expect(screen.getByText("€2.50")).toBeInTheDocument();
            expect(screen.getByLabelText("Add to cart")).toBeInTheDocument();
        });
    });

    it("Test add product to cart", async () => {
        store = mockStore(initialState)

        const addProductToCart = jest.spyOn(ProductRequest, "addProductToCart");
        addProductToCart.mockReturnValue(Promise.resolve({ "status": 200, "message": "Product successfully added to the cart!" }));

        renderCard();

        await waitFor(() => {
            expect(screen.getByLabelText("Add to cart")).toBeInTheDocument();
        });

        screen.getByLabelText("Add to cart").click();

        await waitFor(() => {
            expect(screen.getByText("The product has been successfully added to the cart!")).toBeInTheDocument();
        });
    });
});
