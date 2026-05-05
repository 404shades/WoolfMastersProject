package scaler.project.ecommercemasterbackendproject.payments;

// the call to the webhook url didn't come from the provider (wrong or missing signature),
// or it can't be read. nothing is changed for it
public class InvalidWebhookException extends Exception {

    public InvalidWebhookException(String message) {
        super(message);
    }
}
