package scaler.project.ecommercemasterbackendproject.payments;

// the provider can't take this payment because of something the customer can fix
// (ex: no phone number in the profile). unlike other gateway errors it is shown to the customer
public class InvalidPaymentRequestException extends PaymentGatewayException {

    public InvalidPaymentRequestException(String message) {
        super(message);
    }
}
