package scaler.project.ecommercemasterbackendproject.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class VendorSignUpRequestDTO extends SignUpRequestDTO {
    @Valid
    @NotNull(message = "vendorProfile is required")
    private VendorProfileRequestDTO vendorProfile;
}
