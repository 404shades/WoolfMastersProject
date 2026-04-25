package scaler.project.ecommercemasterbackendproject.dtos;

import jakarta.validation.constraints.Size;
import lombok.Data;

// address is optional, without it the default address from the customer profile is used
@Data
public class CheckoutRequestDTO {
    @Size(max = 500, message = "shippingAddress can be at most 500 characters")
    private String shippingAddress;
}
