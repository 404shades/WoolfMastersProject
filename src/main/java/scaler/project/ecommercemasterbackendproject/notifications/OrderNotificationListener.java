package scaler.project.ecommercemasterbackendproject.notifications;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;

// Emails the customer when their order changes.
// AFTER_COMMIT: runs only once the order change is really saved. A checkout that rolls back
// (ex: out of stock, inventory issue, validation error) published an event too, but it is thrown away with the transaction.
// @Async: runs on the notification threads, so the customer's request doesn't wait for the mail
// server, and a mail error can't fail or undo the order.
@Component
public class OrderNotificationListener {
    private static final Logger log = LoggerFactory.getLogger(OrderNotificationListener.class);

    OrderEmailComposer composer;
    NotificationSender sender;

    public OrderNotificationListener(OrderEmailComposer composer, NotificationSender sender) {
        this.composer = composer;
        this.sender = sender;
    }

    @Async("notificationExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderEvent(OrderEvent event) {
        try {
            sender.send(composer.compose(event));
            log.info("Sent {} email for order {} (event {})", event.type(), event.orderId(), event.eventId());
        } catch (RuntimeException e) {
            log.error("Could not send {} email for order {} (event {}): {}",
                    event.type(), event.orderId(), event.eventId(), e.getMessage());
        }
    }
}
