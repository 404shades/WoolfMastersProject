package scaler.project.ecommercemasterbackendproject.repositories;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;
import scaler.project.ecommercemasterbackendproject.models.Cart;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface CartRepository extends JpaRepository<Cart, UUID> {

    Optional<Cart> findByUser_Email(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Cart> findForUpdateByUser_Email(String email);
}
