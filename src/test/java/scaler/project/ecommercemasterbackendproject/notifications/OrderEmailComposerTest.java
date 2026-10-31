package scaler.project.ecommercemasterbackendproject.notifications;

import org.junit.jupiter.api.Test;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventType;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class OrderEmailComposerTest {

    private static final UUID ORDER_ID = UUID.fromString("3f2a9c1e-0000-0000-0000-000000000000");
    private final OrderEmailComposer composer = new OrderEmailComposer("INR", Duration.ofMinutes(30));

    @Test
    void placedEmailListsItemsTotalAndAddress() {
        Notification n = composer.compose(event(OrderEventType.ORDER_PLACED, "Asha"));

        assertEquals("asha@test.com", n.to());
        assertEquals("Order #3F2A9C1E placed", n.subject());
        assertTrue(n.body().startsWith("Hi Asha,"));
        assertTrue(n.body().contains("2 x Pixel Phone  INR 200.00"));
        assertTrue(n.body().contains("Total: INR 250.50"));
        assertTrue(n.body().contains("Shipping to: 12 MG Road, Pune"));
        assertTrue(n.body().contains("Complete the payment and the sellers will start packing."));
    }

    @Test
    void everyEventTypeHasItsOwnSubject() {
        assertEquals("Payment received for order #3F2A9C1E", composer.compose(event(OrderEventType.ORDER_PAID, "Asha")).subject());
        assertEquals("Items from order #3F2A9C1E are on the way", composer.compose(event(OrderEventType.ORDER_SHIPPED, "Asha")).subject());
        assertEquals("Order #3F2A9C1E cancelled", composer.compose(event(OrderEventType.ORDER_CANCELLED, "Asha")).subject());
        assertEquals("Order #3F2A9C1E expired", composer.compose(event(OrderEventType.ORDER_EXPIRED, "Asha")).subject());
    }

    @Test
    void customerWithoutNameStillGetsAGreeting() {
        assertTrue(composer.compose(event(OrderEventType.ORDER_PAID, null)).body().startsWith("Hi there,"));
    }

    private OrderEvent event(OrderEventType type, String name) {
        List<OrderEvent.Item> items = List.of(
                new OrderEvent.Item("Pixel Phone", 2, new BigDecimal("200")),
                new OrderEvent.Item("Phone Case", 1, new BigDecimal("50.5")));
        return new OrderEvent(UUID.randomUUID(), type, ORDER_ID, "asha@test.com", name,
                new BigDecimal("250.50"), "12 MG Road, Pune", items, Instant.now());
    }
}
