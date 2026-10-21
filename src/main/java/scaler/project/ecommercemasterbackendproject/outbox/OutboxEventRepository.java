package scaler.project.ecommercemasterbackendproject.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    // oldest first, so events of one order go out in the order they happened
    @Query(value = "select sys_id from outbox_events where status = 'PENDING' and next_attempt_at <= :now " +
            "order by created_at limit :limit", nativeQuery = true)
    List<UUID> findDueIds(@Param("now") LocalDateTime now, @Param("limit") int limit);

    // locks the row until the transaction ends. skip locked: if another relay (another app instance)
    // is already working on it, this returns nothing instead of waiting, so each event is handled
    // by one relay only. the status check sees the latest value, a row just SENT by the other one is skipped
    @Query(value = "select * from outbox_events where sys_id = :id and status = 'PENDING' for update skip locked", nativeQuery = true)
    Optional<OutboxEvent> lockIfPending(@Param("id") UUID id);

    @Modifying
    @Query("delete from OutboxEvent e where e.status = :status and e.sentAt < :before")
    int deleteByStatusAndSentAtBefore(@Param("status") OutboxStatus status, @Param("before") LocalDateTime before);
}
