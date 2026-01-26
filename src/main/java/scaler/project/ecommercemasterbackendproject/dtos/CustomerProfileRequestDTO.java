package scaler.project.ecommercemasterbackendproject.dtos;

import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class CustomerProfileRequestDTO {
    @Pattern(regexp = "^[0-9+\\- ]{7,20}$", message = "phone is not valid")
    private String phone;

    private String defaultAddress;
}
