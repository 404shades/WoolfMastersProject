package scaler.project.ecommercemasterbackendproject.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class VendorProfileRequestDTO {
    @NotBlank(message = "businessName is required")
    private String businessName;

    @Size(min = 15, max = 15, message = "gstNumber should be 15 characters")
    private String gstNumber;

    @NotBlank(message = "pickupAddress is required")
    private String pickupAddress;
}
