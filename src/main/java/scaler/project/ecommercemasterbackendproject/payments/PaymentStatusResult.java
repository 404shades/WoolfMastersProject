package scaler.project.ecommercemasterbackendproject.payments;

import java.math.BigDecimal;

// amountPaid is what the provider says was paid, PaymentService checks it against our order
public record PaymentStatusResult(GatewayPaymentStatus status,
                                  String providerPaymentId,
                                  BigDecimal amountPaid,
                                  String failureReason) {
}
