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
import org.springframework.mail.MailSendException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventPublisher;
import scaler.project.ecommercemasterbackendproject.events.OrderEventType;
import scaler.project.ecommercemasterbackendproject.models.Product;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

// The real order flow, with the sender replaced by a mock that records what would be emailed.
// Emails go out on another thread after the commit, so checks wait a little (timeout / after)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderNotificationIT {

    private static final Map<String, String> ADDRESS = Map.of("shippingAddress", "12 MG Road, Pune");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private OrderEventPublisher orderEventPublisher;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @MockitoBean
    private NotificationSender sender;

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
        verify(sender, timeout(5000)).send(argThat(mail(email, "placed")));

        payWithFakeProvider(customer, order.getOrderId());
        verify(sender, timeout(5000)).send(argThat(mail(email, "Payment received")));

        UUID item = order.getItems().get(0).getItemId();
        assertEquals(HttpStatus.OK, restTemplate.exchange("/vendor/order-items/" + item + "/ship", HttpMethod.PATCH,
                new HttpEntity<>(bearer(seller)), String.class).getStatusCode());
        verify(sender, timeout(5000)).send(argThat(mail(email, "on the way")));

        // verifying the same payment again finds it already paid, no second "paid" email
        verify(sender, after(500).times(3)).send(argThat(n -> n.to().equals(email)));
    }

    @Test
    void customerIsEmailedWhenTheyCancel() {
        String email = newCustomerEmail();
        String customer = login(email, "Customer@123");
        addToCart(customer, createProduct(admin()), 1);
        OrderResponseDTO order = checkout(customer);

        restTemplate.postForEntity("/orders/" + order.getOrderId() + "/cancel", new HttpEntity<>(bearer(customer)), String.class);
        verify(sender, timeout(5000)).send(argThat(mail(email, "cancelled")));
    }

    @Test
    void emailIsSentOnANotificationThreadNotTheRequestThread() {
        AtomicReference<String> thread = new AtomicReference<>();
        doAnswer(call -> {
            thread.set(Thread.currentThread().getName());
            return null;
        }).when(sender).send(any());

        String email = newCustomerEmail();
        String customer = login(email, "Customer@123");
        addToCart(customer, createProduct(admin()), 1);
        checkout(customer);

        verify(sender, timeout(5000)).send(argThat(mail(email, "placed")));
        assertTrue(thread.get().startsWith("notify-"), thread.get());
    }

    @Test
    void mailServerDownDoesNotFailTheOrder() {
        doThrow(new MailSendException("SMTP server not reachable")).when(sender).send(any());

        String email = newCustomerEmail();
        String customer = login(email, "Customer@123");
        addToCart(customer, createProduct(admin()), 1);

        ResponseEntity<OrderResponseDTO> res = restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(customer)), OrderResponseDTO.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        verify(sender, timeout(5000)).send(argThat(mail(email, "placed")));
        // the order is still there
        assertEquals(HttpStatus.OK, restTemplate.exchange("/orders/" + res.getBody().getOrderId(), HttpMethod.GET,
                new HttpEntity<>(bearer(customer)), String.class).getStatusCode());
    }

    @Test
    void eventFromARolledBackTransactionIsNeverSent() {
        String email = newCustomerEmail();
        transactionTemplate.executeWithoutResult(status -> {
            orderEventPublisher.publish(new OrderEvent(UUID.randomUUID(), OrderEventType.ORDER_PLACED, UUID.randomUUID(),
                    email, "Ghost", BigDecimal.TEN, "nowhere", List.of(), Instant.now()));
            status.setRollbackOnly();
        });
        verify(sender, after(1000).never()).send(argThat(n -> n.to().equals(email)));
    }

    @Test
    void failedCheckoutSendsNothing() {
        String email = newCustomerEmail();
        String customer = login(email, "Customer@123");
        UUID product = createProduct(admin());
        addToCart(customer, product, 1);
        // the stock (2) is gone before this customer checks out
        restTemplate.exchange("/products/" + product + "/stock", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("change", -2), bearer(admin())), String.class);

        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(customer)), String.class).getStatusCode());
        verify(sender, after(1000).never()).send(argThat(n -> n.to().equals(email)));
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
