package scaler.project.ecommercemasterbackendproject.dtos;

import lombok.Data;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.Payment;
import scaler.project.ecommercemasterbackendproject.models.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

// same shape for every provider. checkoutData is only filled when a payment is started
@Data
public class PaymentResponseDTO {
    private UUID paymentId;
    private UUID orderId;
    private OrderStatus orderStatus;
    private String provider;
    private PaymentStatus status;
    private BigDecimal amount;
    private String currency;
    private String providerOrderId;
    private String providerPaymentId;
    private String failureReason;
    private Map<String, String> checkoutData;
    // the app's own checkout page for this payment: open it in a browser to pay
    private String checkoutUrl;
    private LocalDateTime createdAt;

    public static PaymentResponseDTO from(Payment payment) {
        PaymentResponseDTO dto = new PaymentResponseDTO();
        dto.setPaymentId(payment.getSysId());
        dto.setOrderId(payment.getOrder().getSysId());
        dto.setOrderStatus(payment.getOrder().getStatus());
        dto.setProvider(payment.getProvider());
        dto.setStatus(payment.getStatus());
        dto.setAmount(payment.getAmount());
        dto.setCurrency(payment.getCurrency());
        dto.setProviderOrderId(payment.getProviderOrderId());
        dto.setProviderPaymentId(payment.getProviderPaymentId());
        dto.setFailureReason(payment.getFailureReason());
        dto.setCreatedAt(payment.getCreatedAt());
        return dto;
    }
}
