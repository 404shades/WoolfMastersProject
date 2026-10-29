package scaler.project.ecommercemasterbackendproject.payments;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

// our payment id goes to the provider as the reference, so a payment can always be matched back.
// customerPhone can be null, a provider that needs it rejects the request (Cashfree does)
// payBefore: after this the provider should refuse the payment
public record CreatePaymentRequest(UUID paymentId,
                                   UUID orderId,
                                   BigDecimal amount,
                                   String currency,
                                   UUID customerId,
                                   String customerName,
                                   String customerEmail,
                                   String customerPhone,
                                   OffsetDateTime payBefore) {
}
