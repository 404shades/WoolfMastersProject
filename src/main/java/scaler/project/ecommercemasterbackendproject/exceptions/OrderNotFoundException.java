package scaler.project.ecommercemasterbackendproject.exceptions;

import java.util.UUID;

public class OrderNotFoundException extends Exception {
    private final UUID orderId;

    public OrderNotFoundException(UUID orderId) {
        super("Order not found");
        this.orderId = orderId;
    }

    public UUID getOrderId() {
        return orderId;
    }
}
