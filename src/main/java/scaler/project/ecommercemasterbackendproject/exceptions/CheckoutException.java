package scaler.project.ecommercemasterbackendproject.exceptions;

// the cart can't be turned into an order (empty, item not for sale, no address)
public class CheckoutException extends Exception {
    private final String errorCode;

    public CheckoutException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
