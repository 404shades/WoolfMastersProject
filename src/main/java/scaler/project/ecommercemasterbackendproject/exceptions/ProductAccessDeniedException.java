package scaler.project.ecommercemasterbackendproject.exceptions;

import java.util.UUID;

public class ProductAccessDeniedException extends Exception {
    private final UUID productId;

    public ProductAccessDeniedException(UUID productId) {
        super("You can only change products that you have added");
        this.productId = productId;
    }

    public UUID getProductId() {
        return productId;
    }
}
