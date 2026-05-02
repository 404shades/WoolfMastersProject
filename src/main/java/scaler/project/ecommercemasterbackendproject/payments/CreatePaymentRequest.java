package scaler.project.ecommercemasterbackendproject.payments;

import java.math.BigDecimal;
import java.util.UUID;

// our payment id goes to the provider as the reference, so a payment can always be matched back.
// customerPhone can be null, a provider that needs it rejects the request (Cashfree does)
public record CreatePaymentRequest(UUID paymentId,
                                   UUID orderId,
                                   BigDecimal amount,
                                   String currency,
                                   UUID customerId,
                                   String customerName,
                                   String customerEmail,
                                   String customerPhone) {
}
