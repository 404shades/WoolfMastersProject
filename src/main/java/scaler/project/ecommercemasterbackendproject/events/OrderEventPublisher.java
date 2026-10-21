package scaler.project.ecommercemasterbackendproject.events;

// Services announce order events through this and don't know who listens or how the event is passed
public interface OrderEventPublisher {
    void publish(OrderEvent event);
}
