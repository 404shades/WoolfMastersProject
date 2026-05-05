package scaler.project.ecommercemasterbackendproject.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import scaler.project.ecommercemasterbackendproject.models.Payment;
import scaler.project.ecommercemasterbackendproject.models.PaymentStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    List<Payment> findAllByOrder_SysIdOrderByCreatedAtDesc(UUID orderId);

    Optional<Payment> findBySysIdAndOrder_SysId(UUID paymentId, UUID orderId);

    boolean existsByOrder_SysIdAndStatus(UUID orderId, PaymentStatus status);

    // only ids, so the payment is read after its order is locked and never from a old copy
    @Query("select p.sysId from Payment p where p.provider = :provider and p.providerOrderId = :providerOrderId")
    Optional<UUID> findIdByProviderOrder(@Param("provider") String provider, @Param("providerOrderId") String providerOrderId);

    @Query("select p.order.sysId from Payment p where p.sysId = :paymentId")
    Optional<UUID> findOrderIdById(@Param("paymentId") UUID paymentId);

    @Query("select p.sysId from Payment p where p.status = :status and p.createdAt < :before and p.createdAt > :after")
    List<UUID> findIdsByStatusCreatedBetween(@Param("status") PaymentStatus status,
                                             @Param("after") LocalDateTime after,
                                             @Param("before") LocalDateTime before);
}
