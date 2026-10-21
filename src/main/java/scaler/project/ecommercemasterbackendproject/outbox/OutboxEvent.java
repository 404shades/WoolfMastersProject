package scaler.project.ecommercemasterbackendproject.outbox;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

// One row per event, saved in the same transaction as the change it is about.
// sysId is the event's own id (OrderEvent.eventId), so the same event can't be stored twice.
// payload is the event as json, the relay turns it back into an OrderEvent
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    @Id
    private UUID sysId;

    @Column(nullable = false)
    private String eventType;

    // the order this event is about
    @Column(nullable = false)
    private UUID aggregateId;

    @Column(nullable = false)
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OutboxStatus status = OutboxStatus.PENDING;

    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false)
    private LocalDateTime nextAttemptAt;

    private String lastError;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime sentAt;
}
