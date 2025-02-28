import React from "react";
import { render, screen, fireEvent } from "@testing-library/react";
import QuantityInput from "../app/components/QuantityInput";

describe("Quantity input Tests", () => {
    it("Test quantity input functional", () => {
        const onSave = jest.fn();

        render(
            <QuantityInput id={1} defaultValue={1} handleSaveProduct={onSave} />
        );

        const incrementButton = screen.getByTestId("AddIcon");
        const decrementButton = screen.getByTestId("RemoveIcon");
        const input = document.getElementById("quantity-input-1") as HTMLInputElement;

        expect(input.value).toBe("1");

        fireEvent.click(incrementButton);
        expect(input.value).toBe("2");

        fireEvent.click(decrementButton);
        expect(input.value).toBe("1");

        fireEvent.click(decrementButton);
        expect(input.value).toBe("1");
        expect(onSave).toHaveBeenCalled();
    });
});
