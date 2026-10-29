package scaler.project.ecommercemasterbackendproject.models;

// PLACED: ordered, waiting for payment
// PAID: payment confirmed by the provider, sellers can ship now
// COMPLETED: every item that wasn't cancelled is delivered
// CANCELLED: cancelled by the customer before anything was shipped
// EXPIRED: not paid within order.payment-timeout, closed by OrderExpiryJob and the stock released
// REFUNDED: refunded
public enum OrderStatus {
    PLACED,
    PAID,
    COMPLETED,
    CANCELLED,
    EXPIRED,
    REFUNDED
}
