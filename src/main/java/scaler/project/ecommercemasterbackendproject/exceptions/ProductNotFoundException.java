package scaler.project.ecommercemasterbackendproject.exceptions;

import java.util.UUID;

public class ProductNotFoundException extends Exception{
private final Long errorCode;
private final String errorMessage;
private final UUID productId;

    public ProductNotFoundException(Long errorCode, String errorMessage, UUID productId) {
        super(errorMessage);
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.productId = productId;
    }

    public Long getErrorCode() {
        return errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public UUID getProductId() {
        return productId;
    }
}
