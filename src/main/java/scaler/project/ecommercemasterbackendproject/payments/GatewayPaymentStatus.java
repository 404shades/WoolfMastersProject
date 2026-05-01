package scaler.project.ecommercemasterbackendproject.payments;

// every provider has its own status words, each gateway maps them to these three
public enum GatewayPaymentStatus {
    PENDING,
    PAID,
    FAILED
}
