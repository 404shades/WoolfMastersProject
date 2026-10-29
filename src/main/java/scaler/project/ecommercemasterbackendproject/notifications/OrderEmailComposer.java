package scaler.project.ecommercemasterbackendproject.notifications;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

// Turns an order event into the email text.
@Component
public class OrderEmailComposer {
    String currency;
    Duration paymentTimeout;

    public OrderEmailComposer(@Value("${payment.currency}") String currency,
                              @Value("${order.payment-timeout}") Duration paymentTimeout) {
        this.currency = currency;
        this.paymentTimeout = paymentTimeout;
    }

    public Notification compose(OrderEvent event) {
        String number = orderNumber(event);
        String hello = "Hi " + (event.customerName() == null || event.customerName().isBlank() ? "there" : event.customerName()) + ",\n\n";
        return switch (event.type()) {
            case ORDER_PLACED -> new Notification(event.customerEmail(), "Order " + number + " placed",
                    hello + "Thanks for your order " + number + ". These items are kept for you:\n\n"
                            + items(event) + "\nTotal: " + money(event.totalAmount()) + "\n"
                            + "Shipping to: " + event.shippingAddress() + "\n\n"
                            + "Complete the payment and the sellers will start packing.\n");
            case ORDER_PAID -> new Notification(event.customerEmail(), "Payment received for order " + number,
                    hello + "We received your payment of " + money(event.totalAmount()) + " for order " + number + ".\n"
                            + "The sellers will ship your items soon, we'll email you when they are on the way.\n");
            case ORDER_SHIPPED -> new Notification(event.customerEmail(), "Items from order " + number + " are on the way",
                    hello + "These items from order " + number + " have been shipped:\n\n"
                            + items(event) + "\nShipping to: " + event.shippingAddress() + "\n");
            case ORDER_CANCELLED -> new Notification(event.customerEmail(), "Order " + number + " cancelled",
                    hello + "Your order " + number + " has been cancelled. It wasn't paid, so nothing was charged.\n");
            case ORDER_EXPIRED -> new Notification(event.customerEmail(), "Order " + number + " expired",
                    hello + "We didn't receive the payment for order " + number + " within " + paymentTimeout.toMinutes()
                            + " minutes, so it has been cancelled. Nothing was charged. If the order was already paid, we will refund the full amount within 3-5 working days.\n"
                            + "You can place the order again any time.\n");
        };
    }

    // the first 8 characters of the id are enough for a person to tell their orders apart
    private String orderNumber(OrderEvent event) {
        return "#" + event.orderId().toString().substring(0, 8).toUpperCase();
    }

    private String items(OrderEvent event) {
        StringBuilder lines = new StringBuilder();
        for (OrderEvent.Item item : event.items()) {
            lines.append("  ").append(item.quantity()).append(" x ").append(item.title())
                    .append("  ").append(money(item.lineTotal())).append("\n");
        }
        return lines.toString();
    }

    private String money(BigDecimal amount) {
        return currency + " " + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
