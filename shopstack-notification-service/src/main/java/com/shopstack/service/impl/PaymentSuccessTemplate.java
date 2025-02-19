package com.shopstack.service.impl;

import com.shopstack.model.NotificationContent;
import com.shopstack.service.NotificationTemplate;
import com.shopstack.utils.CurrencyFormatter;
import com.shopstack.utils.NotificationType;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * The payment success notification.
 */
@Service
public class PaymentSuccessTemplate implements NotificationTemplate {

    /**
     * Get the Notification Type of the template.
     *
     * @return the notification type.
     */
    @Override
    public NotificationType getType() {
        return NotificationType.PAYMENT_SUCCESS;
    }

    /**
     * Builds the notification content using data from event.
     *
     * @param data is the data sent from event.
     *
     * @return the notification content.
     */
    @Override
    public NotificationContent build(Map<String, Object> data) {
        Object amount = data.get("amount");
        Object currency = data.get("currency");
        Integer orderId = (Integer) data.get("orderId");
        Integer paymentId = (Integer) data.get("paymentId");

        return new NotificationContent(
            String.format("Payment with ID %s successful", paymentId),
            String.format("Your payment of %s for order with ID %s was successful.",
                CurrencyFormatter.format(amount, currency), orderId)
        );
    }
}
