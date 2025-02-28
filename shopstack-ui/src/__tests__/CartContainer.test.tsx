import React from "react";
import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import CartContainer from "../app/components/pages/cart/CartContainer";
import * as CartItemsRequest from "../app/api/CartItemsRequest";
import * as ProductRequest from "../app/api/ProductRequest";
import * as OrderRequest from "../app/api/OrderRequest";
import * as PaymentRequest from "../app/api/PaymentRequest";
import * as PaymentConfirmation from "../app/utils/PaymentConfirmation";
import * as PromotionRequest from "../app/api/PromotionRequest";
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

    afterEach(() => {
        // The checkout test installs a Stripe global and module spies. Restore
        // both so the next test never mounts a card or reuses a pending result.
        delete (window as any).Stripe;
        jest.restoreAllMocks();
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


    it("applies a server-priced coupon and shows the discount", async () => {
        store = mockStore(initialState);

        jest.spyOn(CartItemsRequest, 'getCartItems')
            .mockReturnValue(Promise.resolve(cartPage([item], 10)) as any);
        const quotePromotion = jest.spyOn(PromotionRequest, 'quotePromotion');
        quotePromotion.mockResolvedValue({
            code: 'SAVE10',
            subtotalAmount: 10,
            taxAmount: 0,
            discountAmount: 1,
            totalAmount: 9,
            currency: 'EUR',
        } as any);

        renderCart();

        await waitFor(() => {
            expect(screen.getByLabelText("Coupon code")).toBeInTheDocument();
        });
        fireEvent.change(screen.getByLabelText("Coupon code"), {
            target: { value: "save10" },
        });
        fireEvent.click(screen.getByRole("button", { name: "Apply" }));

        await waitFor(() => {
            expect(screen.getByTestId("coupon-applied")).toBeInTheDocument();
            expect(screen.getByTestId("cart-discount")).toHaveTextContent("€1.00");
            expect(screen.getByTestId("cart-total")).toHaveTextContent("€9.00");
        });
        expect(quotePromotion).toHaveBeenCalledWith("SAVE10");
    });

    it("rejects a coupon when the server returns an error", async () => {
        store = mockStore(initialState);

        jest.spyOn(CartItemsRequest, 'getCartItems')
            .mockReturnValue(Promise.resolve(cartPage([item], 10)) as any);
        jest.spyOn(PromotionRequest, 'quotePromotion')
            .mockResolvedValue({ status: 400 } as any);

        renderCart();

        await waitFor(() => {
            expect(screen.getByLabelText("Coupon code")).toBeInTheDocument();
        });
        fireEvent.change(screen.getByLabelText("Coupon code"), {
            target: { value: "BOGUS" },
        });
        fireEvent.click(screen.getByRole("button", { name: "Apply" }));

        await waitFor(() => {
            expect(screen.getByText("This coupon is not valid for your cart.")).toBeInTheDocument();
        });
    });

    it("does not show success before Stripe confirms the payment", async () => {
        store = mockStore(initialState);

        const cardElement = {
            mount: jest.fn((selector: string) => {
                const container = document.querySelector(selector);
                if (container) {
                    container.innerHTML = "<div>card</div>";
                }
            }),
            clear: jest.fn(),
        };
        const stripe = {
            elements: () => ({ create: () => cardElement }),
            createPaymentMethod: jest.fn().mockResolvedValue({ paymentMethod: { id: "pm_1" } }),
        };
        (window as any).Stripe = jest.fn(() => stripe);

        jest.spyOn(CartItemsRequest, 'getCartItems')
            .mockReturnValue(Promise.resolve(cartPage([item], 2.5)) as any);
        jest.spyOn(OrderRequest, 'createOrder').mockResolvedValue({ id: 55, status: 'CREATED' } as any);
        jest.spyOn(PaymentRequest, 'processPayment').mockResolvedValue({ status: 200 });

        let resolveConfirmation: (outcome: PaymentConfirmation.PaymentOutcome) => void = () => {};
        jest.spyOn(PaymentConfirmation, 'waitForPaymentConfirmation')
            .mockReturnValue(new Promise(resolve => {
                resolveConfirmation = resolve;
            }));

        renderCart();

        await waitFor(() => {
            expect(document.getElementById("card-element")?.children.length).toBeGreaterThan(0);
        });
        fireEvent.change(screen.getByLabelText("Cardholder Name"), {
            target: { value: "Test Buyer" },
        });
        fireEvent.click(screen.getByRole("button", { name: /Proceed to Checkout/i }));

        await waitFor(() => {
            expect(screen.getByTestId("payment-pending-alert")).toBeInTheDocument();
        });
        expect(screen.queryByText("Order placed successfully!")).not.toBeInTheDocument();
        expect(PaymentRequest.processPayment).toHaveBeenCalled();

        act(() => {
            resolveConfirmation("SUCCEEDED");
        });

        await waitFor(() => {
            expect(screen.getByText("Order placed successfully!")).toBeInTheDocument();
        });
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
