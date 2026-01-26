package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.VendorProfileRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorProfileResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.ProfileNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorProfileAlreadyExistsException;
import scaler.project.ecommercemasterbackendproject.models.VendorStatus;

import java.util.List;
import java.util.UUID;

public interface VendorProfileService {

    public VendorProfileResponseDTO apply(String email, VendorProfileRequestDTO request) throws VendorProfileAlreadyExistsException;
    public VendorProfileResponseDTO getProfile(String email) throws ProfileNotFoundException;
    public VendorProfileResponseDTO updateProfile(String email, VendorProfileRequestDTO request) throws ProfileNotFoundException;
    public List<VendorProfileResponseDTO> getProfiles(VendorStatus status);
    public VendorProfileResponseDTO updateStatus(UUID userId, VendorStatus status) throws ProfileNotFoundException;
    public boolean isApproved(UUID userId);

}
