package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;
import scaler.project.ecommercemasterbackendproject.models.VendorProfile;
import scaler.project.ecommercemasterbackendproject.models.VendorStatus;

import java.util.UUID;

@Data
public class VendorProfileResponseDTO {
    private UUID userId;
    private String email;
    private String businessName;
    private String gstNumber;
    private String pickupAddress;
    private VendorStatus status;

    public static VendorProfileResponseDTO from(VendorProfile profile) {
        VendorProfileResponseDTO dto = new VendorProfileResponseDTO();
        dto.setUserId(profile.getUser().getSysId());
        dto.setEmail(profile.getUser().getEmail());
        dto.setBusinessName(profile.getBusinessName());
        dto.setGstNumber(profile.getGstNumber());
        dto.setPickupAddress(profile.getPickupAddress());
        dto.setStatus(profile.getStatus());
        return dto;
    }
}
