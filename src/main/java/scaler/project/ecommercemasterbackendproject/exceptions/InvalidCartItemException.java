package scaler.project.ecommercemasterbackendproject.exceptions;

import java.util.UUID;

// the request is valid json but breaks a cart rule (too many, not for sale, out of stock)
public class InvalidCartItemException extends Exception {
    private final UUID productId;

    public InvalidCartItemException(UUID productId, String message) {
        super(message);
        this.productId = productId;
    }

    public UUID getProductId() {
        return productId;
    }
}
