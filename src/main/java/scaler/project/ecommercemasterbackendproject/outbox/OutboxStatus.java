package scaler.project.ecommercemasterbackendproject.outbox;

// PENDING: saved, waiting for the relay (or waiting for its next try after a failure)
// SENT: every handler finished it
// FAILED: gave up after outbox.max-attempts tries, needs a person to look at last_error
public enum OutboxStatus {
    PENDING,
    SENT,
    FAILED
}
