import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import CartItemCard from "../app/components/pages/cart/CartItemCard";
import * as CartItemsRequest from "../app/api/CartItemsRequest";
import * as ProductRequest from "../app/api/ProductRequest";
import { SnackbarProvider } from "../app/components/SnackbarProvider";

import { Provider } from 'react-redux';
import configureStore from 'redux-mock-store';
import { Store } from "redux";
import "../app/utils/mockJsdom";

describe("Cart Item Tests", () => {
    const initialState = { jwt: { token: "jwtkey", refreshToken: "refresh123" }, username: { sub: "user" }, roles: { roles: { roles: [{ id: 1, name: "USER" }] } }, lang: { lang: "ENG" } };
    const mockStore = configureStore();
    let store: Store;
    const mockOnUpdate = jest.fn();

    const renderCard = () => render(
        <Provider store={store}>
            <SnackbarProvider>
                <MemoryRouter>
                    <CartItemCard id={1} productId={1} price="2.5" quantity={1} title="Apple" key={1} onUpdate={mockOnUpdate} />
                </MemoryRouter>
            </SnackbarProvider>
        </Provider>
    );

    beforeEach(() => {
        mockOnUpdate.mockClear();
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());
    });

    it("Test Cart Items displayed", async () => {
        store = mockStore(initialState);

        renderCard();

        await waitFor(() => {
            expect(screen.getByText("Apple")).toBeInTheDocument();
            expect(screen.getByText("€2.50")).toBeInTheDocument();
            expect(document.getElementById("quantity-input-1")).toBeInTheDocument();
            expect(screen.getByTestId("delete-icon")).toBeInTheDocument();
        });
    });

    it("Test delete cart item", async () => {
        store = mockStore(initialState);

        const deleteCartItem = jest.spyOn(CartItemsRequest, 'deleteCartItem');
        deleteCartItem.mockReturnValue(Promise.resolve({ "status": 200, "message": "Cart item successfully deleted!" }));

        renderCard();

        await waitFor(() => {
            expect(screen.getByTestId("delete-icon")).toBeInTheDocument();
        });

        screen.getByTestId("delete-icon").click();

        const dialog = await screen.findByRole("dialog");
        within(dialog).getByRole("button", { name: "Delete" }).click();

        await waitFor(() => {
            expect(screen.getByText("The cart item has been deleted successfully!")).toBeInTheDocument();
        });
        expect(deleteCartItem).toHaveBeenCalledWith(1);
        expect(mockOnUpdate).toHaveBeenCalledWith(1, 0);
    });

    it("Test save cart item after a quantity change", async () => {
        store = mockStore(initialState);

        const changeQuantity = jest.spyOn(CartItemsRequest, 'changeQuantity');
        changeQuantity.mockReturnValue(Promise.resolve({ "status": 200, "message": "Cart item successfully updated!" }));

        renderCard();

        await waitFor(() => {
            expect(screen.getByTestId("AddIcon")).toBeInTheDocument();
        });

        fireEvent.click(screen.getByTestId("AddIcon"));

        await waitFor(() => {
            expect(changeQuantity).toHaveBeenCalledWith(1, 2);
        });
        expect(mockOnUpdate).toHaveBeenCalledWith(1, 2);
    });
});
