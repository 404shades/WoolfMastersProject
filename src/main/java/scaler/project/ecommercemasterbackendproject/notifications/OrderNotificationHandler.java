package scaler.project.ecommercemasterbackendproject.notifications;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventHandler;

// Emails the customer when their order changes. Called by the outbox relay, never by a request,
// so the customer never waits for the mail server.
// A mail error is not caught here on purpose: it goes back to the relay, which tries again later
@Component
public class OrderNotificationHandler implements OrderEventHandler {
    private static final Logger log = LoggerFactory.getLogger(OrderNotificationHandler.class);

    OrderEmailComposer composer;
    NotificationSender sender;

    public OrderNotificationHandler(OrderEmailComposer composer, NotificationSender sender) {
        this.composer = composer;
        this.sender = sender;
    }

    @Override
    public void handle(OrderEvent event) {
        sender.send(composer.compose(event));
        log.info("Sent {} email for order {} (event {})", event.type(), event.orderId(), event.eventId());
    }
}
