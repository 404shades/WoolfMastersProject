package scaler.project.ecommercemasterbackendproject.dtos;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class RefreshTokenRequestDTO {
    @NotBlank(message = "refreshToken is required")
    private String refreshToken;
}
