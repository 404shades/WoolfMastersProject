package scaler.project.ecommercemasterbackendproject.exceptions;

import java.util.UUID;

public class CartItemNotFoundException extends Exception {
    private final UUID productId;

    public CartItemNotFoundException(UUID productId) {
        super("This product is not in your cart");
        this.productId = productId;
    }

    public UUID getProductId() {
        return productId;
    }
}
