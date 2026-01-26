package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;
import scaler.project.ecommercemasterbackendproject.models.CustomerProfile;

import java.util.UUID;

@Data
public class CustomerProfileResponseDTO {
    private UUID userId;
    private String phone;
    private String defaultAddress;

    public static CustomerProfileResponseDTO from(CustomerProfile profile) {
        CustomerProfileResponseDTO dto = new CustomerProfileResponseDTO();
        dto.setUserId(profile.getUser().getSysId());
        dto.setPhone(profile.getPhone());
        dto.setDefaultAddress(profile.getDefaultAddress());
        return dto;
    }
}
