package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;

import java.math.BigDecimal;
import java.util.UUID;

@Data
public class CartItemResponseDTO {
    private UUID productId;
    private String title;
    private BigDecimal unitPrice;
    private int quantity;
    private BigDecimal lineTotal;
    private boolean available;
    private int availableStock;
}
