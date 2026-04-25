package scaler.project.ecommercemasterbackendproject.dtos;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class StockChangeRequestDTO {
    @NotNull(message = "change is required")
    private Integer change;
}
