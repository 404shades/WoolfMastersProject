package scaler.project.ecommercemasterbackendproject.dtos;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class CartItemQuantityRequestDTO {
    @NotNull(message = "quantity is required")
    @Min(value = 1, message = "quantity should be at least 1")
    private Integer quantity;
}
