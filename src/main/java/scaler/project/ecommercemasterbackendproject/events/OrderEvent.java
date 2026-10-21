package scaler.project.ecommercemasterbackendproject.events;

import scaler.project.ecommercemasterbackendproject.models.Order;
import scaler.project.ecommercemasterbackendproject.models.OrderItem;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// "Some event happened to an order". It holds copies of the values, not the full Order entity:
// it is saved as json in the outbox and handled later by the relay, on another thread, when the
// entity can't load its lazy fields any more and could have changed anyway.
// eventId is unique per event, it stops the same event being handled twice.
// items: the whole order items present
public record OrderEvent(UUID eventId,
                         OrderEventType type,
                         UUID orderId,
                         String customerEmail,
                         String customerName,
                         BigDecimal totalAmount,
                         String shippingAddress,
                         List<Item> items,
                         Instant occurredAt) {

    public record Item(String title, int quantity, BigDecimal lineTotal) {
    }

    public static OrderEvent of(OrderEventType type, Order order) {
        return of(type, order, order.getItems());
    }

    public static OrderEvent of(OrderEventType type, Order order, List<OrderItem> items) {
        List<Item> copied = items.stream()
                .map(i -> new Item(i.getProductTitle(), i.getQuantity(), i.getLineTotal()))
                .toList();
        return new OrderEvent(UUID.randomUUID(), type, order.getSysId(),
                order.getUser().getEmail(), order.getUser().getName(),
                order.getTotalAmount(), order.getShippingAddress(), copied, Instant.now());
    }
}
