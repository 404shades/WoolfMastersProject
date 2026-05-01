package scaler.project.ecommercemasterbackendproject.payments;

// the provider couldn't be reached or refused the call. the details go to the log,
// the customer only gets a "try again" message
public class PaymentGatewayException extends Exception {

    public PaymentGatewayException(String message) {
        super(message);
    }

    public PaymentGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
