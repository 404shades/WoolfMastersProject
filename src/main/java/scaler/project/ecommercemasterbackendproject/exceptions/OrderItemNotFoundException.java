package scaler.project.ecommercemasterbackendproject.exceptions;

import java.util.UUID;

public class OrderItemNotFoundException extends Exception {
    private final UUID itemId;

    public OrderItemNotFoundException(UUID itemId) {
        super("Order item not found");
        this.itemId = itemId;
    }

    public UUID getItemId() {
        return itemId;
    }
}
