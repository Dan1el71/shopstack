import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import CartContainer from "../app/components/pages/cart/CartContainer";
import * as CartItemsRequest from "../app/api/CartItemsRequest";
import * as ProductRequest from "../app/api/ProductRequest";
import { SnackbarProvider } from "../app/components/SnackbarProvider";

import { Provider } from 'react-redux';
import configureStore from 'redux-mock-store';
import { Store } from "redux";
import "../app/utils/mockJsdom";

const cartPage = (data: any[], totalPrice: number) => ({
    data,
    currentPage: 0,
    totalPages: 1,
    totalItems: data.length,
    totalPrice,
    pageSize: 5,
    hasNext: false,
    hasPrevious: false,
});

describe("Cart Container Tests", () => {
    const initialState = { jwt: { token: "jwtkey", refreshToken: "refresh123" }, username: { sub: "user" }, info: { info: { roles: [{ id: 1, name: "USER" }], email: null }}, lang: { lang: "ENG" }, theme: { theme: "false" } };
    const mockStore = configureStore();
    let store: Store;

    const item = { id: 1, "productId": 1, "name": "Apple", "price": 2.5, "cartId": 1, "quantity": 1 };

    const renderCart = () => render(
        <Provider store={store}>
            <SnackbarProvider>
                <MemoryRouter>
                    <CartContainer />
                </MemoryRouter>
            </SnackbarProvider>
        </Provider>
    );

    beforeEach(() => {
        jest.spyOn(ProductRequest, 'getProductPhoto').mockResolvedValue(new Blob());
    });

    it("Test Cart Items displayed", async () => {
        store = mockStore(initialState);

        const getCartItems = jest.spyOn(CartItemsRequest, 'getCartItems');
        getCartItems.mockReturnValue(Promise.resolve(cartPage([item], 2.5)) as any);

        renderCart();

        await waitFor(() => {
            expect(screen.getByText("Apple")).toBeInTheDocument();
            expect(screen.getAllByText("€2.50").length).toBeGreaterThan(1);
            expect(document.getElementById("quantity-input-1")).toBeInTheDocument();
        });
    });

    it("Test minimum order message uses the EUR helper", async () => {
        store = mockStore(initialState);

        const getCartItems = jest.spyOn(CartItemsRequest, 'getCartItems');
        getCartItems.mockReturnValue(Promise.resolve(cartPage([], 0)) as any);

        renderCart();

        await waitFor(() => {
            expect(screen.getByText("Order total must be at least €0.50 to checkout.")).toBeInTheDocument();
        });
    });

    it("Test delete cart item", async () => {
        store = mockStore(initialState);

        const getCartItems = jest.spyOn(CartItemsRequest, 'getCartItems');
        getCartItems.mockReturnValue(Promise.resolve(cartPage([item], 2.5)) as any);

        const deleteCartItem = jest.spyOn(CartItemsRequest, 'deleteCartItem');
        deleteCartItem.mockReturnValue(Promise.resolve({ "status": 200, "message": "Cart item successfully deleted!" }));

        renderCart();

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
    });

    it("Test quantity update", async () => {
        store = mockStore(initialState);

        const getCartItems = jest.spyOn(CartItemsRequest, 'getCartItems');
        getCartItems.mockReturnValue(Promise.resolve(cartPage([item], 2.5)) as any);

        const changeQuantity = jest.spyOn(CartItemsRequest, 'changeQuantity');
        changeQuantity.mockReturnValue(Promise.resolve({ "status": 200, "message": "Cart item successfully updated!" }));

        renderCart();

        await waitFor(() => {
            expect(screen.getByTestId("AddIcon")).toBeInTheDocument();
        });

        fireEvent.click(screen.getByTestId("AddIcon"));

        await waitFor(() => {
            expect(changeQuantity).toHaveBeenCalledWith(1, 2);
            expect(screen.getAllByText("€5.00").length).toBeGreaterThan(0);
        });
    });
});
