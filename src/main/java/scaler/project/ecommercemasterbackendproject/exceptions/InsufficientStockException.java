package scaler.project.ecommercemasterbackendproject.exceptions;

import java.util.UUID;

// a seller tried to sell more stock than there is available
public class InsufficientStockException extends Exception {
    private final UUID productId;
    private final int available;

    public InsufficientStockException(UUID productId, int available) {
        super("Stock can't go below 0, only " + available + " in stock");
        this.productId = productId;
        this.available = available;
    }

    public UUID getProductId() {
        return productId;
    }

    public int getAvailable() {
        return available;
    }
}
