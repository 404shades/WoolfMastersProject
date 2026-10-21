package scaler.project.ecommercemasterbackendproject.notifications;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatcher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventPublisher;
import scaler.project.ecommercemasterbackendproject.events.OrderEventType;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.outbox.OutboxRelay;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

// The real order flow, with the sender replaced by a mock that records what would be emailed.
// The relay is off in tests (scheduling.enabled=false), so each test runs it itself: first the
// event must be in the outbox, then the relay delivers it
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderNotificationIT {

    private static final Map<String, String> ADDRESS = Map.of("shippingAddress", "12 MG Road, Pune");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private OrderEventPublisher orderEventPublisher;

    @Autowired
    private OutboxRelay outboxRelay;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private NotificationSender sender;

    @Value("${outbox.max-attempts}")
    private int maxAttempts;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void customerIsEmailedWhenTheOrderIsPlacedPaidAndShipped() {
        String email = newCustomerEmail();
        String customer = login(email, "Customer@123");
        String seller = approvedVendor();
        UUID product = createProduct(seller);
        addToCart(customer, product, 2);

        OrderResponseDTO order = checkout(customer);
        outboxRelay.relayDueEvents();
        verify(sender).send(argThat(mail(email, "placed")));

        payWithFakeProvider(customer, order.getOrderId());
        outboxRelay.relayDueEvents();
        verify(sender).send(argThat(mail(email, "Payment received")));

        UUID item = order.getItems().get(0).getItemId();
        assertEquals(HttpStatus.OK, restTemplate.exchange("/vendor/order-items/" + item + "/ship", HttpMethod.PATCH,
                new HttpEntity<>(bearer(seller)), String.class).getStatusCode());
        outboxRelay.relayDueEvents();
        verify(sender).send(argThat(mail(email, "on the way")));

        // verifying the same payment again finds it already paid, no second "paid" event.
        // running the relay again doesn't send anything twice either
        outboxRelay.relayDueEvents();
        verify(sender, times(3)).send(argThat(n -> n.to().equals(email)));
        assertEquals(List.of("ORDER_PLACED", "ORDER_PAID", "ORDER_SHIPPED"), eventTypes(order.getOrderId()));
        assertEquals(List.of("SENT", "SENT", "SENT"), statuses(order.getOrderId()));
    }

    @Test
    void customerIsEmailedWhenTheyCancel() {
        String email = newCustomerEmail();
        String customer = login(email, "Customer@123");
        addToCart(customer, createProduct(admin()), 1);
        OrderResponseDTO order = checkout(customer);

        restTemplate.postForEntity("/orders/" + order.getOrderId() + "/cancel", new HttpEntity<>(bearer(customer)), String.class);
        outboxRelay.relayDueEvents();
        verify(sender).send(argThat(mail(email, "cancelled")));
    }

    @Test
    void theEventIsSavedWithTheOrderAndNothingIsSentBeforeTheRelayRuns() {
        String email = newCustomerEmail();
        String customer = login(email, "Customer@123");
        addToCart(customer, createProduct(admin()), 1);
        OrderResponseDTO order = checkout(customer);

        // the order request itself never talks to the mail server
        assertEquals(List.of("PENDING"), statuses(order.getOrderId()));
        verify(sender, never()).send(argThat(n -> n.to().equals(email)));

        outboxRelay.relayDueEvents();
        assertEquals(List.of("SENT"), statuses(order.getOrderId()));
        verify(sender).send(argThat(mail(email, "placed")));
    }

    @Test
    void mailServerDownKeepsTheEventAndTriesAgainLater() {
        String email = newCustomerEmail();
        // the first try fails, the next one works
        doThrow(new MailSendException("550 Too many emails per second")).doNothing()
                .when(sender).send(argThat(n -> n.to().equals(email)));
        String customer = login(email, "Customer@123");
        addToCart(customer, createProduct(admin()), 1);

        ResponseEntity<OrderResponseDTO> res = restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(customer)), OrderResponseDTO.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        UUID orderId = res.getBody().getOrderId();

        outboxRelay.relayDueEvents();
        Map<String, Object> row = outboxRow(orderId);
        assertEquals("PENDING", row.get("status"));
        assertEquals(1, row.get("attempts"));
        assertTrue(((String) row.get("last_error")).contains("Too many emails per second"));
        assertEquals(true, row.get("waits"), "next try should be in the future");

        // not due yet, so a run right now leaves it alone
        outboxRelay.relayDueEvents();
        verify(sender, times(1)).send(argThat(n -> n.to().equals(email)));

        // time passes
        jdbcTemplate.update("update outbox_events set next_attempt_at = next_attempt_at - interval '1 hour' where aggregate_id = ?", orderId);
        outboxRelay.relayDueEvents();
        verify(sender, times(2)).send(argThat(n -> n.to().equals(email)));
        assertEquals("SENT", outboxRow(orderId).get("status"));
        assertNull(outboxRow(orderId).get("last_error"));
    }

    @Test
    void givesUpAfterTheLastTry() {
        String email = newCustomerEmail();
        doThrow(new MailSendException("mailbox unavailable")).when(sender).send(argThat(n -> n.to().equals(email)));
        UUID orderId = publishTestEvent(email);

        // already failed every try but one
        jdbcTemplate.update("update outbox_events set attempts = ? where aggregate_id = ?", maxAttempts - 1, orderId);
        outboxRelay.relayDueEvents();

        Map<String, Object> row = outboxRow(orderId);
        assertEquals("FAILED", row.get("status"));
        assertEquals(maxAttempts, row.get("attempts"));
        // FAILED is never picked up again
        jdbcTemplate.update("update outbox_events set next_attempt_at = next_attempt_at - interval '1 hour' where aggregate_id = ?", orderId);
        outboxRelay.relayDueEvents();
        verify(sender, times(1)).send(argThat(n -> n.to().equals(email)));
    }

    @Test
    void twoRelaysAtOnceSendEveryEventOnce() throws Exception {
        // slow sends, so both relays are working at the same time
        doAnswer(call -> {
            Thread.sleep(30);
            return null;
        }).when(sender).send(any());
        List<String> emails = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String email = newCustomerEmail();
            emails.add(email);
            publishTestEvent(email);
        }

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<Integer> first = pool.submit(() -> outboxRelay.relayDueEvents());
        Future<Integer> second = pool.submit(() -> outboxRelay.relayDueEvents());
        first.get();
        second.get();
        pool.shutdown();

        for (String email : emails) {
            verify(sender, times(1)).send(argThat(n -> n.to().equals(email)));
        }
    }

    @Test
    void eventFromARolledBackTransactionIsNeverSaved() {
        UUID orderId = UUID.randomUUID();
        transactionTemplate.executeWithoutResult(status -> {
            orderEventPublisher.publish(testEvent(orderId, "ghost-" + UUID.randomUUID() + "@test.com"));
            status.setRollbackOnly();
        });
        assertEquals(List.of(), statuses(orderId));
    }

    @Test
    void publishingOutsideATransactionIsRefused() {
        assertThrows(IllegalTransactionStateException.class,
                () -> orderEventPublisher.publish(testEvent(UUID.randomUUID(), "nobody@test.com")));
    }

    @Test
    void failedCheckoutSavesNoEvent() {
        String email = newCustomerEmail();
        String customer = login(email, "Customer@123");
        UUID product = createProduct(admin());
        addToCart(customer, product, 1);
        // the stock (2) is gone before this customer checks out
        restTemplate.exchange("/products/" + product + "/stock", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("change", -2), bearer(admin())), String.class);

        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(customer)), String.class).getStatusCode());
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from outbox_events where payload like ?", Integer.class, "%" + email + "%"));
    }

    private UUID publishTestEvent(String email) {
        UUID orderId = UUID.randomUUID();
        transactionTemplate.executeWithoutResult(status -> orderEventPublisher.publish(testEvent(orderId, email)));
        return orderId;
    }

    private OrderEvent testEvent(UUID orderId, String email) {
        return new OrderEvent(UUID.randomUUID(), OrderEventType.ORDER_PLACED, orderId,
                email, "Test", BigDecimal.TEN, "nowhere", List.of(), Instant.now());
    }

    private List<String> eventTypes(UUID orderId) {
        return jdbcTemplate.queryForList("select event_type from outbox_events where aggregate_id = ? order by created_at", String.class, orderId);
    }

    private List<String> statuses(UUID orderId) {
        return jdbcTemplate.queryForList("select status from outbox_events where aggregate_id = ? order by created_at", String.class, orderId);
    }

    private Map<String, Object> outboxRow(UUID orderId) {
        return jdbcTemplate.queryForMap("select status, attempts, last_error, next_attempt_at > localtimestamp as waits " +
                "from outbox_events where aggregate_id = ?", orderId);
    }

    // helpers

    private ArgumentMatcher<Notification> mail(String to, String subjectPart) {
        return n -> n.to().equals(to) && n.subject().contains(subjectPart);
    }

    private OrderResponseDTO checkout(String token) {
        ResponseEntity<OrderResponseDTO> res = restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(token)), OrderResponseDTO.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        return res.getBody();
    }

    private void payWithFakeProvider(String token, UUID orderId) {
        Map payment = restTemplate.postForEntity("/orders/" + orderId + "/payments",
                new HttpEntity<>(bearer(token)), Map.class).getBody();
        restTemplate.postForEntity("/payments/fake/" + payment.get("providerOrderId") + "/complete",
                new HttpEntity<>(Map.of("success", true), bearer(token)), Void.class);
        String verifyUrl = "/orders/" + orderId + "/payments/" + payment.get("paymentId") + "/verify";
        assertEquals(HttpStatus.OK, restTemplate.postForEntity(verifyUrl, new HttpEntity<>(bearer(token)), Map.class).getStatusCode());
        // a second verify (double click, or webhook + verify) must not send a second email
        restTemplate.postForEntity(verifyUrl, new HttpEntity<>(bearer(token)), Map.class);
    }

    private void addToCart(String token, UUID productId, int quantity) {
        ResponseEntity<String> res = restTemplate.postForEntity("/cart/items",
                new HttpEntity<>(Map.of("productId", productId, "quantity", quantity), bearer(token)), String.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
    }

    private UUID createProduct(String token) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Notify Product " + UUID.randomUUID());
        body.put("description", "for notification test");
        body.put("price", 99.5);
        body.put("stock", 2);
        body.put("category", Map.of("title", "Notify Category", "description", "for notification test"));
        ResponseEntity<Product> res = restTemplate.postForEntity("/products", new HttpEntity<>(body, bearer(token)), Product.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody().getSysId();
    }

    private String newCustomerEmail() {
        String email = "notify-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Notify Customer", "email", email, "password", "Customer@123"), String.class);
        return email;
    }

    private String approvedVendor() {
        String email = "notify-vendor-" + UUID.randomUUID() + "@test.com";
        Map<String, Object> signUp = Map.of("name", "Notify Vendor", "email", email, "password", "Vendor@123",
                "vendorProfile", Map.of("businessName", "Notify Shop", "pickupAddress", "Warehouse 1"));
        UserResponseDTO vendor = restTemplate.postForEntity("/auth/signup/vendor", signUp, UserResponseDTO.class).getBody();
        restTemplate.exchange("/admin/vendors/" + vendor.getSysId() + "/approve", HttpMethod.PATCH,
                new HttpEntity<>(bearer(admin())), String.class);
        return login(email, "Vendor@123");
    }

    private String admin() {
        return login(adminEmail, adminPassword);
    }

    private String login(String email, String password) {
        ResponseEntity<LoginResponseDTO> res = restTemplate.postForEntity("/auth/login",
                Map.of("email", email, "password", password), LoginResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody().getAccessToken();
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
