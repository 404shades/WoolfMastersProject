package scaler.project.ecommercemasterbackendproject.models;

// each vendor moves their own items PENDING -> SHIPPED -> DELIVERED
public enum OrderItemStatus {
    PENDING,
    SHIPPED,
    DELIVERED,
    CANCELLED
}
