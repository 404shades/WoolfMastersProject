package scaler.project.ecommercemasterbackendproject.repositories;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;
import scaler.project.ecommercemasterbackendproject.models.LoginCode;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface LoginCodeRepository extends JpaRepository<LoginCode, UUID> {

    // locked for the same reason as refresh tokens, a code must not be used twice in parallel
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LoginCode> findByCodeHash(String codeHash);
}
