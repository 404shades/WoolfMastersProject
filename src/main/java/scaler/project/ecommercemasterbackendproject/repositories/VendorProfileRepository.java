package scaler.project.ecommercemasterbackendproject.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import scaler.project.ecommercemasterbackendproject.models.VendorProfile;
import scaler.project.ecommercemasterbackendproject.models.VendorStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface VendorProfileRepository extends JpaRepository<VendorProfile, UUID> {

    Optional<VendorProfile> findByUser_SysId(UUID userId);

    Optional<VendorProfile> findByUser_Email(String email);

    List<VendorProfile> findAllByStatus(VendorStatus status);

    boolean existsByUser_SysIdAndStatus(UUID userId, VendorStatus status);
}
