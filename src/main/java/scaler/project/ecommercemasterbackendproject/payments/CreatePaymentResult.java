package scaler.project.ecommercemasterbackendproject.payments;

import java.util.Map;

// providerOrderId: the provider's id for this payment, used later to check its status.
// checkoutData: whatever that provider's checkout needs on the frontend (Cashfree a
// payment_session_id, Razorpay an order id and key). a map, so the API stays the same for all
public record CreatePaymentResult(String providerOrderId, Map<String, String> checkoutData) {
}
