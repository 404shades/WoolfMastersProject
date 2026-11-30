package scaler.project.ecommercemasterbackendproject.payments;

import java.math.BigDecimal;
import java.util.Map;

import org.springframework.http.HttpHeaders;

// What every payment provider has to do for us. PaymentService only knows this interface,
// so Cashfree, Razorpay or any other provider is one new class that implements it,
// and nothing else in the app changes.
// Implementations only translate between our neutral objects and the provider's API,
// the business rules (who can pay, how much, when an order is PAID) stay in PaymentService.
public interface PaymentGateway {

    // the name stored with each payment and used in payment.provider, example: "CASHFREE"
    String name();

    // starts a payment at the provider and returns what the frontend needs to open its checkout
    CreatePaymentResult createPayment(CreatePaymentRequest request) throws PaymentGatewayException;

    // asks the provider what happened, the answer we trust (never the browser)
    PaymentStatusResult fetchStatus(String providerOrderId) throws PaymentGatewayException;

    // what a checkout page needs to open the provider's payment window for a payment started
    default Map<String, String> checkoutData(String providerOrderId, BigDecimal amount, String currency) throws PaymentGatewayException {
        throw new PaymentGatewayException(name() + " has no browser checkout");
    }

    // Checks that a webhook really comes from this provider (its signature) and tells which of
    // our payments it is about. Nothing else is taken from the body: PaymentService then calls
    // fetchStatus, so the result is the same as a verify and the body's format doesn't matter.
    // A provider without webhooks just keeps this default.
    default PaymentWebhookEvent parseWebhook(HttpHeaders headers, String rawBody) throws InvalidWebhookException {
        throw new InvalidWebhookException(name() + " doesn't send webhooks");
    }
}
