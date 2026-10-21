package scaler.project.ecommercemasterbackendproject.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventPublisher;

import java.time.LocalDateTime;

// The transactional outbox. Publishing an event = saving a row, in the same transaction as the
// order change. Both are saved or neither is: an order can't exist without its event, and a
// rolled back checkout leaves no event behind. OutboxRelay delivers the rows afterwards.
// This fixes the "dual write" problem, where the order was saved but the email could
// still be lost (mail error, or the app stopping between commit and send).
// MANDATORY: calling this outside a transaction is a bug (the event wouldn't be tied to anything),
// so it fails loudly instead of quietly saving the row on its own
@Component
public class OutboxOrderEventPublisher implements OrderEventPublisher {
    OutboxEventRepository outboxEventRepository;
    ObjectMapper objectMapper;

    public OutboxOrderEventPublisher(OutboxEventRepository outboxEventRepository, ObjectMapper objectMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(OrderEvent event) {
        OutboxEvent row = new OutboxEvent();
        row.setSysId(event.eventId());
        row.setEventType(event.type().name());
        row.setAggregateId(event.orderId());
        row.setPayload(toJson(event));
        row.setNextAttemptAt(LocalDateTime.now());
        outboxEventRepository.save(row);
    }

    private String toJson(OrderEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write event " + event.eventId() + " as json", e);
        }
    }
}
