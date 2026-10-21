package scaler.project.ecommercemasterbackendproject.events;

// Something that reacts to order events (emails today, later maybe analytics or any other notification).
// The outbox relay gives every event to every handler.
// Throwing means "not done": the relay keeps the event and tries again later. Delivery is
// at least once, so a handler can see the same event again (exkpl: email sent, then the app
// stopped before the event was marked sent)
public interface OrderEventHandler {
    void handle(OrderEvent event);
}
