package scaler.project.ecommercemasterbackendproject.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventHandler;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

// Handles one outbox row in its own transaction: lock it, give the event to every handler,
// then save how it went. A failure is caught and written to the row (attempts, last_error,
// next try), so the transaction still commits that. Only a issue/bug/error in here rolls back, and then
// the row simply stays PENDING for the next run
@Component
public class OutboxEventProcessor {
    private static final Logger log = LoggerFactory.getLogger(OutboxEventProcessor.class);
    private static final int MAX_ERROR_LENGTH = 1000;

    OutboxEventRepository outboxEventRepository;
    List<OrderEventHandler> handlers;
    ObjectMapper objectMapper;
    int maxAttempts;
    Duration baseDelay;
    Duration maxDelay;

    public OutboxEventProcessor(OutboxEventRepository outboxEventRepository,
                                List<OrderEventHandler> handlers,
                                ObjectMapper objectMapper,
                                @Value("${outbox.max-attempts}") int maxAttempts,
                                @Value("${outbox.retry.base-delay}") Duration baseDelay,
                                @Value("${outbox.retry.max-delay}") Duration maxDelay) {
        this.outboxEventRepository = outboxEventRepository;
        this.handlers = handlers;
        this.objectMapper = objectMapper;
        this.maxAttempts = maxAttempts;
        this.baseDelay = baseDelay;
        this.maxDelay = maxDelay;
    }

    // false when there was nothing to do: another relay has the row, or it isn't PENDING any more
    @Transactional(rollbackFor = Exception.class)
    public boolean process(UUID eventId) {
        OutboxEvent row = outboxEventRepository.lockIfPending(eventId).orElse(null);
        if (row == null) {
            return false;
        }

        OrderEvent event;
        try {
            event = objectMapper.readValue(row.getPayload(), OrderEvent.class);
        } catch (JsonProcessingException e) {
            // trying again can't fix a payload we can't read
            giveUp(row, "Unreadable payload: " + e.getOriginalMessage());
            return true;
        }

        try {
            for (OrderEventHandler handler : handlers) {
                handler.handle(event);
            }
            row.setStatus(OutboxStatus.SENT);
            row.setSentAt(LocalDateTime.now());
            row.setLastError(null);
        } catch (RuntimeException e) {
            failed(row, e);
        }
        return true;
    }

    // waits longer after every failure: 10s, 20s, 40s ... up to outbox.retry.max-delay.
    // a mail server that rate limits us (Mailtrap's free plan) or is down for a while gets time
    // to recover instead of being hit again straight away
    private void failed(OutboxEvent row, RuntimeException e) {
        int attempts = row.getAttempts() + 1;
        row.setAttempts(attempts);
        String error = e.getClass().getSimpleName() + ": " + e.getMessage();
        if (attempts >= maxAttempts) {
            giveUp(row, error);
            return;
        }
        Duration wait = baseDelay.multipliedBy(1L << Math.min(attempts - 1, 20));
        if (wait.compareTo(maxDelay) > 0) {
            wait = maxDelay;
        }
        row.setNextAttemptAt(LocalDateTime.now().plus(wait));
        row.setLastError(shorten(error));
        log.warn("Event {} ({}) failed, try {} of {}, next in {}s: {}",
                row.getSysId(), row.getEventType(), attempts, maxAttempts, wait.toSeconds(), error);
    }

    private void giveUp(OutboxEvent row, String error) {
        row.setStatus(OutboxStatus.FAILED);
        row.setLastError(shorten(error));
        log.error("Event {} ({}) for order {} gave up after {} tries: {}",
                row.getSysId(), row.getEventType(), row.getAggregateId(), row.getAttempts(), error);
    }

    private String shorten(String error) {
        return error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error;
    }
}
