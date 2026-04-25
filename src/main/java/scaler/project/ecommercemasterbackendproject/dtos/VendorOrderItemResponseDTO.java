package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;
import scaler.project.ecommercemasterbackendproject.models.OrderItem;
import scaler.project.ecommercemasterbackendproject.models.OrderItemStatus;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Data
public class VendorOrderItemResponseDTO {
    private UUID itemId;
    private UUID orderId;
    private OrderStatus orderStatus;
    private UUID productId;
    private String title;
    private BigDecimal unitPrice;
    private int quantity;
    private BigDecimal lineTotal;
    private OrderItemStatus status;
    private String buyerName;
    private String shippingAddress;
    private LocalDateTime orderedAt;

    public static VendorOrderItemResponseDTO from(OrderItem item) {
        VendorOrderItemResponseDTO dto = new VendorOrderItemResponseDTO();
        dto.setItemId(item.getSysId());
        dto.setOrderId(item.getOrder().getSysId());
        dto.setOrderStatus(item.getOrder().getStatus());
        dto.setProductId(item.getProduct() == null ? null : item.getProduct().getSysId());
        dto.setTitle(item.getProductTitle());
        dto.setUnitPrice(item.getUnitPrice());
        dto.setQuantity(item.getQuantity());
        dto.setLineTotal(item.getLineTotal());
        dto.setStatus(item.getStatus());
        dto.setBuyerName(item.getOrder().getUser().getName());
        dto.setShippingAddress(item.getOrder().getShippingAddress());
        dto.setOrderedAt(item.getOrder().getCreatedAt());
        return dto;
    }
}
