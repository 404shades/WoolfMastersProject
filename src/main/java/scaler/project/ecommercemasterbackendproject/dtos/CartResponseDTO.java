package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class CartResponseDTO {
    private List<CartItemResponseDTO> items = new ArrayList<>();
    private int totalQuantity;
    private BigDecimal totalPrice = BigDecimal.ZERO.setScale(2);
}
