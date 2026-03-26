package scaler.project.ecommercemasterbackendproject.dtos;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginCodeRequestDTO {
    @NotBlank(message = "code is required")
    private String code;
}
