package scaler.project.ecommercemasterbackendproject.payments;

// a webhook whose signature checked out: which payment it is about, by the provider's order id for it
public record PaymentWebhookEvent(String providerOrderId) {
}
