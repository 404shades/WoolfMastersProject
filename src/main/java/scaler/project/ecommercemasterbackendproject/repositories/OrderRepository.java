package scaler.project.ecommercemasterbackendproject.repositories;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import scaler.project.ecommercemasterbackendproject.models.Order;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID> {

    List<Order> findAllByUser_EmailOrderByCreatedAtDesc(String email);

    // only the owner's order is found, someone else's order id gives "not found" like a wrong id
    Optional<Order> findBySysIdAndUser_Email(UUID orderId, String email);

    // customer cancel and vendor ship lock the same order row, so they can't both win
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Order> findForUpdateBySysId(UUID orderId);

    List<Order> findAllByOrderByCreatedAtDesc();

    List<Order> findAllByStatusOrderByCreatedAtDesc(OrderStatus status);

    // only ids, each order is locked and read again before it is expired
    @Query("select o.sysId from Order o where o.status = :status and o.createdAt < :before order by o.createdAt")
    List<UUID> findIdsByStatusCreatedBefore(@Param("status") OrderStatus status, @Param("before") LocalDateTime before);
}
