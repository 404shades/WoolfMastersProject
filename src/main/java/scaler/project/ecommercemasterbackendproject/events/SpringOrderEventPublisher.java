package scaler.project.ecommercemasterbackendproject.events;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

// Hands the event to Spring. Called inside the service's transaction.
@Component
public class SpringOrderEventPublisher implements OrderEventPublisher {
    ApplicationEventPublisher applicationEventPublisher;

    public SpringOrderEventPublisher(ApplicationEventPublisher applicationEventPublisher) {
        this.applicationEventPublisher = applicationEventPublisher;
    }

    @Override
    public void publish(OrderEvent event) {
        applicationEventPublisher.publishEvent(event);
    }
}
