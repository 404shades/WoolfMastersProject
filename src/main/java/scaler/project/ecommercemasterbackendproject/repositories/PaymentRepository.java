package scaler.project.ecommercemasterbackendproject.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import scaler.project.ecommercemasterbackendproject.models.Payment;
import scaler.project.ecommercemasterbackendproject.models.PaymentStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    List<Payment> findAllByOrder_SysIdOrderByCreatedAtDesc(UUID orderId);

    Optional<Payment> findBySysIdAndOrder_SysId(UUID paymentId, UUID orderId);

    boolean existsByOrder_SysIdAndStatus(UUID orderId, PaymentStatus status);
}
