package scaler.project.ecommercemasterbackendproject.dtos;

import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

// What the public checkout page may know about a payment: enough to show it and open the
// provider's window, nothing about the customer (no name, email, address or items).
// checkoutData is only filled while the payment can still be paid
public record PublicCheckoutDTO(UUID paymentId,
                                String orderNumber,
                                String provider,
                                PaymentStatus status,
                                OrderStatus orderStatus,
                                BigDecimal amount,
                                String currency,
                                LocalDateTime payBefore,
                                String failureReason,
                                Map<String, String> checkoutData) {
}
