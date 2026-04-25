package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;
import scaler.project.ecommercemasterbackendproject.models.OrderItem;
import scaler.project.ecommercemasterbackendproject.models.OrderItemStatus;

import java.math.BigDecimal;
import java.util.UUID;

@Data
public class OrderItemResponseDTO {
    private UUID itemId;
    private UUID productId;
    private String title;
    private BigDecimal unitPrice;
    private int quantity;
    private BigDecimal lineTotal;
    private OrderItemStatus status;

    public static OrderItemResponseDTO from(OrderItem item) {
        OrderItemResponseDTO dto = new OrderItemResponseDTO();
        dto.setItemId(item.getSysId());
        dto.setProductId(item.getProduct() == null ? null : item.getProduct().getSysId());
        dto.setTitle(item.getProductTitle());
        dto.setUnitPrice(item.getUnitPrice());
        dto.setQuantity(item.getQuantity());
        dto.setLineTotal(item.getLineTotal());
        dto.setStatus(item.getStatus());
        return dto;
    }
}
