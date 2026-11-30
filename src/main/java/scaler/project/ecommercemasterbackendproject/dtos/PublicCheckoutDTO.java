package scaler.project.ecommercemasterbackendproject.dtos;

import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.PaymentStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

// What the public checkout page may know about a payment: enough to show it and open the
// provider's window, nothing about the customer (no name, email, address or items).
// checkoutData is only filled while the payment can still be paid.
// payBefore carries its offset: the server's clock zone (UTC on AWS) isn't the reviewer's
public record PublicCheckoutDTO(UUID paymentId,
                                String orderNumber,
                                String provider,
                                PaymentStatus status,
                                OrderStatus orderStatus,
                                BigDecimal amount,
                                String currency,
                                OffsetDateTime payBefore,
                                String failureReason,
                                Map<String, String> checkoutData) {
}
