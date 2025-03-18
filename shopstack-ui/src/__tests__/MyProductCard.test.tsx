import React from "react";
import {  render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import * as ProductRequest from "../app/api/ProductRequest";

import { Provider } from 'react-redux';
import configureStore from 'redux-mock-store';
import { Store } from "redux";
import "../app/utils/mockJsdom";
import MyProductCard from "../app/components/pages/products/MyProductCard";

describe("My Product Card Tests", () => {
    const initialState = { jwt: { token: "jwtkey", refreshToken: "refresh123" }, username: { sub: "user" }, roles: { roles: { roles: [{ id: 1, name: "USER" }] } }, lang: { lang: "ENG" } };
    const mockStore = configureStore();
    let store: Store;

    const renderCard = () => render(
        <Provider store={store}>
            <MemoryRouter>
                <MyProductCard id={1} price="2.5" name="Apple" key={1} categories={[]} description={""} />
            </MemoryRouter>
        </Provider>
    );

    it("Test Product Card displayed", async () => {
        store = mockStore(initialState);
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());

        renderCard();

        await waitFor(() => {
            expect(screen.getByText("Apple")).toBeInTheDocument();
            expect(screen.getByText("€2.50")).toBeInTheDocument();
            expect(screen.getByTestId("delete-icon")).toBeInTheDocument();
        });
    });

    it("Test delete Product Card", async () => {
        store = mockStore(initialState);
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());

        const deleteProduct = jest.spyOn(ProductRequest, 'deleteProduct');
        deleteProduct.mockReturnValue(Promise.resolve({ "status": 200, "message": "Product successfully deleted!" }));

        renderCard();

        await waitFor(() => {
            expect(screen.getByTestId("delete-icon")).toBeInTheDocument();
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
