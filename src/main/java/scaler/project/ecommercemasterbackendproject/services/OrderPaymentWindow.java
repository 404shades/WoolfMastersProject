package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import scaler.project.ecommercemasterbackendproject.models.Order;

import java.time.Duration;
import java.time.LocalDateTime;

// How long an order waits for its paymnt to be completed.
// payBy: a payment can be started until order.payment-timeout after payment is initiated (MAX 30 minutes).
// providerCloses: a payment started before payBy gets order.payment-grace more (10 minutes) to
// finish, so someone who opens the payment page at minute 29 isn't cut off at minute 30.
// The provider's payment page closes then (Cashfree order_expiry_time) and OrderExpiryJob
// doesn't expire an order with a started payment before that, so nobody can pay an expired order
// on a page that is still open.
@Component
public class OrderPaymentWindow {
    Duration timeout;
    Duration grace;

    public OrderPaymentWindow(@Value("${order.payment-timeout}") Duration timeout,
                              @Value("${order.payment-grace}") Duration grace) {
        this.timeout = timeout;
        this.grace = grace;
    }

    public LocalDateTime payBy(Order order) {
        return order.getCreatedAt().plus(timeout);
    }

    public LocalDateTime providerCloses(Order order) {
        return payBy(order).plus(grace);
    }

    public Duration timeout() {
        return timeout;
    }
}
