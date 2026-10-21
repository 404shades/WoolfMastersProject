package scaler.project.ecommercemasterbackendproject.outbox;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

// Delivers saved events: every few seconds (outbox.relay.cron) it takes the events that are due
// and hands them to OutboxEventProcessor one by one, oldest first.
// One at a time on purpose: emails go out one after another
// ShedLock lets one app instance run it at a time, and the row lock in the
// processor keeps every event to one relay even if two ever run together.
// Turn it off with outbox.relay.cron=- 
@Component
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    OutboxEventRepository outboxEventRepository;
    OutboxEventProcessor processor;
    int batchSize;
    Duration keepSent;

    public OutboxRelay(OutboxEventRepository outboxEventRepository,
                       OutboxEventProcessor processor,
                       @Value("${outbox.relay.batch-size}") int batchSize,
                       @Value("${outbox.cleanup.keep-sent}") Duration keepSent) {
        this.outboxEventRepository = outboxEventRepository;
        this.processor = processor;
        this.batchSize = batchSize;
        this.keepSent = keepSent;
    }

    @Scheduled(cron = "${outbox.relay.cron}")
    @SchedulerLock(name = "outboxRelay", lockAtMostFor = "${outbox.relay.lock-at-most-for}")
    public void run() {
        int handled = relayDueEvents();
        if (handled > 0) {
            log.info("Outbox relay handled {} events", handled);
        }
    }

    // keeps going while there are due events, a batch at a time. stops when a batch had nothing
    // it could take (all handled by another relay, or none due), so it can't loop forever
    public int relayDueEvents() {
        int handled = 0;
        while (true) {
            List<UUID> due = outboxEventRepository.findDueIds(LocalDateTime.now(), batchSize);
            int handledNow = 0;
            for (UUID eventId : due) {
                if (processor.process(eventId)) {
                    handledNow++;
                }
            }
            handled += handledNow;
            if (due.size() < batchSize || handledNow == 0) {
                return handled;
            }
        }
    }

    // sent events are only kept for a while (outbox.cleanup.keep-sent), FAILED ones stay until a person looks
    @Scheduled(cron = "${outbox.cleanup.cron}", zone = "${outbox.zone}")
    @SchedulerLock(name = "outboxCleanup", lockAtMostFor = "PT10M")
    @Transactional
    public void deleteOldSentEvents() {
        int deleted = outboxEventRepository.deleteByStatusAndSentAtBefore(OutboxStatus.SENT, LocalDateTime.now().minus(keepSent));
        if (deleted > 0) {
            log.info("Deleted {} sent outbox events", deleted);
        }
    }
}
