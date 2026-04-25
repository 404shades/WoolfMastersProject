package scaler.project.ecommercemasterbackendproject.models;

// PLACED: ordered, waiting to be shipped (with payments a PAID step comes after this)
// COMPLETED: every item that wasn't cancelled is delivered
// CANCELLED: cancelled by the customer before anything was shipped
// REFUNDED: refunded
public enum OrderStatus {
    PLACED,
    COMPLETED,
    CANCELLED,
    REFUNDED
}
