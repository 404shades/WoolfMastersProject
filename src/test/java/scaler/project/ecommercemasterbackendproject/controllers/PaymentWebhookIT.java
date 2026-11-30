package scaler.project.ecommercemasterbackendproject.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.PaymentResponseDTO;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.PaymentStatus;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.payments.PaymentReconciler;
import scaler.project.ecommercemasterbackendproject.payments.fake.FakePaymentGateway;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// the customer pays and never comes back: the order gets PAID by the webhook or the fallback job
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class PaymentWebhookIT {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private PaymentReconciler paymentReconciler;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void signedWebhookMarksTheOrderPaidWithoutAnyLogin() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        PaymentResponseDTO payment = start(customer, order.getOrderId());
        payOnFakeProvider(customer, payment.getProviderOrderId());

        // no Authorization header: the provider calls us, the signature is the proof
        assertEquals(HttpStatus.OK, webhook(payment.getProviderOrderId(), FakePaymentGateway.sign(payment.getProviderOrderId())).getStatusCode());

        assertEquals(PaymentStatus.SUCCESS, payments(customer, order.getOrderId())[0].getStatus());
        assertEquals(OrderStatus.PAID, myOrder(customer, order.getOrderId()).getStatus());
    }

    @Test
    void everyReceivedWebhookIsLoggedWithWhatItLedTo(CapturedOutput output) {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        PaymentResponseDTO payment = start(customer, order.getOrderId());
        payOnFakeProvider(customer, payment.getProviderOrderId());

        webhook(payment.getProviderOrderId(), FakePaymentGateway.sign(payment.getProviderOrderId()));

        assertTrue(output.getOut().contains("FAKE webhook for payment " + payment.getPaymentId()
                + " (provider order " + payment.getProviderOrderId() + "): payment SUCCESS, order PAID"), "log line missing");
    }

    @Test
    void webhookWithWrongSignatureChangesNothing() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        PaymentResponseDTO payment = start(customer, order.getOrderId());
        payOnFakeProvider(customer, payment.getProviderOrderId());

        assertEquals(HttpStatus.UNAUTHORIZED, webhook(payment.getProviderOrderId(), "not-a-real-signature").getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, webhook(payment.getProviderOrderId(), null).getStatusCode());
        assertEquals(PaymentStatus.CREATED, payments(customer, order.getOrderId())[0].getStatus());
        assertEquals(OrderStatus.PLACED, myOrder(customer, order.getOrderId()).getStatus());
    }

    @Test
    void webhookBeforePaymentIsDoneOnlyAsksAndWaits() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        PaymentResponseDTO payment = start(customer, order.getOrderId());

        // a real signature, but the provider says it isn't paid yet, so nothing changes
        assertEquals(HttpStatus.OK, webhook(payment.getProviderOrderId(), FakePaymentGateway.sign(payment.getProviderOrderId())).getStatusCode());
        assertEquals(OrderStatus.PLACED, myOrder(customer, order.getOrderId()).getStatus());
    }

    @Test
    void repeatedWebhooksAreHarmless() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        PaymentResponseDTO payment = start(customer, order.getOrderId());
        payOnFakeProvider(customer, payment.getProviderOrderId());
        String signature = FakePaymentGateway.sign(payment.getProviderOrderId());

        for (int i = 0; i < 3; i++) {
            assertEquals(HttpStatus.OK, webhook(payment.getProviderOrderId(), signature).getStatusCode());
        }
        // and the customer's own verify after it agrees
        ResponseEntity<PaymentResponseDTO> verify = restTemplate.postForEntity("/orders/" + order.getOrderId() + "/payments/"
                + payment.getPaymentId() + "/verify", new HttpEntity<>(bearer(customer)), PaymentResponseDTO.class);
        assertEquals(PaymentStatus.SUCCESS, verify.getBody().getStatus());
        assertEquals(1, payments(customer, order.getOrderId()).length);
        assertEquals(OrderStatus.PAID, myOrder(customer, order.getOrderId()).getStatus());
    }

    @Test
    void webhookForUnknownPaymentOrProviderIsHandled() {
        String unknown = "fake_" + UUID.randomUUID();
        // ours to ignore: 200 so the provider stops sending it
        assertEquals(HttpStatus.OK, webhook(unknown, FakePaymentGateway.sign(unknown)).getStatusCode());
        // no such provider
        ResponseEntity<String> res = restTemplate.postForEntity("/payments/webhooks/nopay", new HttpEntity<>("x"), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, res.getStatusCode());
    }

    @Test
    void fallbackJobFinishesPaymentsWhenNoWebhookCame() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        PaymentResponseDTO payment = start(customer, order.getOrderId());
        payOnFakeProvider(customer, payment.getProviderOrderId());

        // the job only looks at payments older than min-age (2 minutes), so make this one older.
        // plain sql, created_at is not updatable through JPA
        jdbcTemplate.update("update payments set created_at = ? where sys_id = ?",
                LocalDateTime.now().minusMinutes(10), payment.getPaymentId());

        paymentReconciler.reconcile();

        assertEquals(PaymentStatus.SUCCESS, payments(customer, order.getOrderId())[0].getStatus());
        assertEquals(OrderStatus.PAID, myOrder(customer, order.getOrderId()).getStatus());
    }

    // helpers

    private ResponseEntity<String> webhook(String body, String signature) {
        HttpHeaders headers = new HttpHeaders();
        if (signature != null) {
            headers.add(FakePaymentGateway.SIGNATURE_HEADER, signature);
        }
        return restTemplate.postForEntity("/payments/webhooks/fake", new HttpEntity<>(body, headers), String.class);
    }

    private PaymentResponseDTO start(String token, UUID orderId) {
        ResponseEntity<PaymentResponseDTO> res = restTemplate.postForEntity("/orders/" + orderId + "/payments",
                new HttpEntity<>(bearer(token)), PaymentResponseDTO.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        return res.getBody();
    }

    private void payOnFakeProvider(String token, String providerOrderId) {
        restTemplate.postForEntity("/payments/fake/" + providerOrderId + "/complete",
                new HttpEntity<>(Map.of("success", true), bearer(token)), Void.class);
    }

    private PaymentResponseDTO[] payments(String token, UUID orderId) {
        return restTemplate.exchange("/orders/" + orderId + "/payments", HttpMethod.GET,
                new HttpEntity<>(bearer(token)), PaymentResponseDTO[].class).getBody();
    }

    private OrderResponseDTO myOrder(String token, UUID orderId) {
        return restTemplate.exchange("/orders/" + orderId, HttpMethod.GET, new HttpEntity<>(bearer(token)), OrderResponseDTO.class).getBody();
    }

    private OrderResponseDTO placeOrder(String customer) {
        Map<String, Object> product = new HashMap<>();
        product.put("title", "Webhook Product " + UUID.randomUUID());
        product.put("description", "for webhook test");
        product.put("price", new BigDecimal("150.00"));
        product.put("stock", 100);
        product.put("category", Map.of("title", "Webhook Category", "description", "for webhook test"));
        UUID productId = restTemplate.postForEntity("/products", new HttpEntity<>(product, bearer(admin())), Product.class).getBody().getSysId();
        restTemplate.postForEntity("/cart/items", new HttpEntity<>(Map.of("productId", productId, "quantity", 1), bearer(customer)), String.class);
        return restTemplate.postForEntity("/orders", new HttpEntity<>(Map.of("shippingAddress", "12 MG Road, Pune"), bearer(customer)),
                OrderResponseDTO.class).getBody();
    }

    private String newCustomer() {
        String email = "hook-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Hook Customer", "email", email, "password", "Customer@123"), String.class);
        return login(email, "Customer@123");
    }

    private String admin() {
        return login(adminEmail, adminPassword);
    }

    private String login(String email, String password) {
        ResponseEntity<LoginResponseDTO> res = restTemplate.postForEntity("/auth/login",
                Map.of("email", email, "password", password), LoginResponseDTO.class);
        return res.getBody().getAccessToken();
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
