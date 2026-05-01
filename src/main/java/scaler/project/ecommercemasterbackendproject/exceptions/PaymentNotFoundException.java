package scaler.project.ecommercemasterbackendproject.exceptions;

import java.util.UUID;

public class PaymentNotFoundException extends Exception {
    private final UUID paymentId;

    public PaymentNotFoundException(UUID paymentId) {
        super("Payment not found");
        this.paymentId = paymentId;
    }

    public UUID getPaymentId() {
        return paymentId;
    }
}
