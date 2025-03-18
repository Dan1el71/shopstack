import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import * as ProductRequest from "../app/api/ProductRequest";

import { Provider } from 'react-redux';
import configureStore from 'redux-mock-store';
import { Store } from "redux";
import "../app/utils/mockJsdom";
import SearchHit from "../app/components/pages/search/SearchHit";

describe("Search Hit Card Tests", () => {
    const initialState = { jwt: { token: "jwtkey", refreshToken: "refresh123" }, username: { sub: "user" }, roles: { roles: { roles: [{ id: 1, name: "USER" }] } }, lang: { lang: "ENG" } };
    const mockStore = configureStore();
    let store: Store;

    const renderHit = () => render(
        <Provider store={store}>
            <MemoryRouter>
                <SearchHit id={1} price={2.5} name="Apple" key={1} />
            </MemoryRouter>
        </Provider>
    );

    beforeEach(() => {
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());
    });

    it("Test Search Hit Card displayed", async () => {
        store = mockStore(initialState);

        renderHit();

        await waitFor(() => {
            expect(screen.getByText("Apple")).toBeInTheDocument();
            expect(screen.getByText("€2.50")).toBeInTheDocument();
            expect(screen.getByTestId("add-icon")).toBeInTheDocument();
        });
    });

    it("Test add Search Hit", async () => {
        store = mockStore(initialState);

        const addProductToCart = jest.spyOn(ProductRequest, 'addProductToCart');
        addProductToCart.mockReturnValue(Promise.resolve({ "status": 200, "message": "The product has been added successfully!" }));

        renderHit();

        await waitFor(() => {
            expect(screen.getByTestId("add-icon")).toBeInTheDocument();
        });

        screen.getByTestId("add-icon").click();

        await waitFor(() => {
            expect(screen.getByText("The product has been added successfully!")).toBeInTheDocument();
        });
    });
});
