package scaler.project.ecommercemasterbackendproject.models;

// CREATED: started at the provider, the customer hasn't finished paying yet
// SUCCESS: the provider confirmed the money was received
// FAILED: declined, cancelled by the customer, or the amount didn't match
public enum PaymentStatus {
    CREATED,
    SUCCESS,
    FAILED
}
