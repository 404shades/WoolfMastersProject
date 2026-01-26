package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.VendorProfileRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorProfileResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.ProfileNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorProfileAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.models.Role;
import scaler.project.ecommercemasterbackendproject.models.RoleName;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.models.VendorProfile;
import scaler.project.ecommercemasterbackendproject.models.VendorStatus;
import scaler.project.ecommercemasterbackendproject.repositories.RoleRepository;
import scaler.project.ecommercemasterbackendproject.repositories.UserRepository;
import scaler.project.ecommercemasterbackendproject.repositories.VendorProfileRepository;

import java.util.List;
import java.util.UUID;

@Service
public class SelfVendorProfileService implements VendorProfileService {
    VendorProfileRepository vendorProfileRepository;
    UserRepository userRepository;
    RoleRepository roleRepository;

    public SelfVendorProfileService(VendorProfileRepository vendorProfileRepository,
                                    UserRepository userRepository,
                                    RoleRepository roleRepository) {
        this.vendorProfileRepository = vendorProfileRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
    }

    // used for vendor signup and for a customer who wants to start selling.
    // a rejected vendor can apply again, it goes back to PENDING
    @Override
    @Transactional
    public VendorProfileResponseDTO apply(String email, VendorProfileRequestDTO request) throws VendorProfileAlreadyExistsException {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("No user found with email " + email));

        VendorProfile profile = vendorProfileRepository.findByUser_SysId(user.getSysId()).orElse(null);
        if (profile != null && profile.getStatus() != VendorStatus.REJECTED) {
            throw new VendorProfileAlreadyExistsException(email);
        }
        if (profile == null) {
            profile = new VendorProfile();
            profile.setUser(user);
        }
        copyDetails(request, profile);
        profile.setStatus(VendorStatus.PENDING);

        Role vendorRole = roleRepository.findByName(RoleName.VENDOR)
                .orElseThrow(() -> new IllegalStateException("Role VENDOR is missing in db"));
        user.getRoles().add(vendorRole);

        return VendorProfileResponseDTO.from(vendorProfileRepository.save(profile));
    }

    @Override
    public VendorProfileResponseDTO getProfile(String email) throws ProfileNotFoundException {
        return VendorProfileResponseDTO.from(findByEmail(email));
    }

    @Override
    @Transactional
    public VendorProfileResponseDTO updateProfile(String email, VendorProfileRequestDTO request) throws ProfileNotFoundException {
        VendorProfile profile = findByEmail(email);
        copyDetails(request, profile);
        return VendorProfileResponseDTO.from(vendorProfileRepository.save(profile));
    }

    @Override
    public List<VendorProfileResponseDTO> getProfiles(VendorStatus status) {
        List<VendorProfile> profiles = status == null
                ? vendorProfileRepository.findAll()
                : vendorProfileRepository.findAllByStatus(status);
        return profiles.stream()
                .map(VendorProfileResponseDTO::from)
                .toList();
    }

    @Override
    @Transactional
    public VendorProfileResponseDTO updateStatus(UUID userId, VendorStatus status) throws ProfileNotFoundException {
        VendorProfile profile = vendorProfileRepository.findByUser_SysId(userId)
                .orElseThrow(() -> new ProfileNotFoundException("No vendor profile found for user " + userId));
        profile.setStatus(status);
        return VendorProfileResponseDTO.from(vendorProfileRepository.save(profile));
    }

    @Override
    public boolean isApproved(UUID userId) {
        return vendorProfileRepository.existsByUser_SysIdAndStatus(userId, VendorStatus.APPROVED);
    }

    private VendorProfile findByEmail(String email) throws ProfileNotFoundException {
        return vendorProfileRepository.findByUser_Email(email)
                .orElseThrow(() -> new ProfileNotFoundException("No vendor profile found for " + email));
    }

    private void copyDetails(VendorProfileRequestDTO request, VendorProfile profile) {
        profile.setBusinessName(request.getBusinessName());
        profile.setGstNumber(request.getGstNumber());
        profile.setPickupAddress(request.getPickupAddress());
    }
}
