package scaler.project.ecommercemasterbackendproject.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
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

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// runs with the fake provider (payment.provider=FAKE in dev and tests)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PaymentIT {

    @Autowired
    private TestRestTemplate restTemplate;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void paidOnlyAfterTheProviderConfirms() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer, "249.50", 2);

        PaymentResponseDTO payment = start(customer, order.getOrderId()).getBody();
        assertEquals("FAKE", payment.getProvider());
        assertEquals(PaymentStatus.CREATED, payment.getStatus());
        assertEquals(new BigDecimal("499.00"), payment.getAmount());
        assertEquals("INR", payment.getCurrency());
        assertNotNull(payment.getCheckoutData().get("payUrl"));

        // the customer hasn't paid yet: checking changes nothing
        assertEquals(PaymentStatus.CREATED, verify(customer, order.getOrderId(), payment.getPaymentId()).getStatus());
        assertEquals(OrderStatus.PLACED, myOrder(customer, order.getOrderId()).getStatus());

        fakeProviderResult(customer, payment.getProviderOrderId(), true, null);
        PaymentResponseDTO verified = verify(customer, order.getOrderId(), payment.getPaymentId());
        assertEquals(PaymentStatus.SUCCESS, verified.getStatus());
        assertNotNull(verified.getProviderPaymentId());
        assertEquals(OrderStatus.PAID, verified.getOrderStatus());

        // verifying again is safe and changes nothing
        assertEquals(PaymentStatus.SUCCESS, verify(customer, order.getOrderId(), payment.getPaymentId()).getStatus());
        // a paid order can't be paid again or cancelled (refunds come later)
        assertEquals(HttpStatus.CONFLICT, startRaw(customer, order.getOrderId()).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, restTemplate.exchange("/orders/" + order.getOrderId() + "/cancel", HttpMethod.POST,
                new HttpEntity<>(bearer(customer)), String.class).getStatusCode());
    }

    @Test
    void failedAttemptThenRetry() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer, "80.00", 1);

        PaymentResponseDTO first = start(customer, order.getOrderId()).getBody();
        fakeProviderResult(customer, first.getProviderOrderId(), false, null);
        PaymentResponseDTO failed = verify(customer, order.getOrderId(), first.getPaymentId());
        assertEquals(PaymentStatus.FAILED, failed.getStatus());
        assertNotNull(failed.getFailureReason());
        assertEquals(OrderStatus.PLACED, failed.getOrderStatus());

        PaymentResponseDTO second = start(customer, order.getOrderId()).getBody();
        assertNotEquals(first.getPaymentId(), second.getPaymentId());
        fakeProviderResult(customer, second.getProviderOrderId(), true, null);
        assertEquals(OrderStatus.PAID, verify(customer, order.getOrderId(), second.getPaymentId()).getOrderStatus());

        PaymentResponseDTO[] history = restTemplate.exchange("/orders/" + order.getOrderId() + "/payments", HttpMethod.GET,
                new HttpEntity<>(bearer(customer)), PaymentResponseDTO[].class).getBody();
        assertEquals(2, history.length);
    }

    @Test
    void wrongAmountFromProviderIsNotAccepted() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer, "500.00", 1);
        PaymentResponseDTO payment = start(customer, order.getOrderId()).getBody();

        fakeProviderResult(customer, payment.getProviderOrderId(), true, new BigDecimal("1.00"));
        PaymentResponseDTO verified = verify(customer, order.getOrderId(), payment.getPaymentId());

        assertEquals(PaymentStatus.FAILED, verified.getStatus());
        assertTrue(verified.getFailureReason().contains("Amount mismatch"));
        assertEquals(OrderStatus.PLACED, verified.getOrderStatus());
    }

    @Test
    void cancelledOrderCanNotBePaid() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer, "20.00", 1);
        restTemplate.exchange("/orders/" + order.getOrderId() + "/cancel", HttpMethod.POST, new HttpEntity<>(bearer(customer)), String.class);

        assertEquals(HttpStatus.CONFLICT, startRaw(customer, order.getOrderId()).getStatusCode());
    }

    @Test
    void onlyTheOwnerCanPayOrSeePayments() {
        String owner = newCustomer();
        String other = newCustomer();
        OrderResponseDTO order = placeOrder(owner, "35.00", 1);
        PaymentResponseDTO payment = start(owner, order.getOrderId()).getBody();

        assertEquals(HttpStatus.NOT_FOUND, startRaw(other, order.getOrderId()).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, restTemplate.exchange("/orders/" + order.getOrderId() + "/payments", HttpMethod.GET,
                new HttpEntity<>(bearer(other)), String.class).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, restTemplate.postForEntity("/orders/" + order.getOrderId() + "/payments/"
                + payment.getPaymentId() + "/verify", new HttpEntity<>(bearer(other)), String.class).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, restTemplate.postForEntity("/orders/" + order.getOrderId() + "/payments/"
                + UUID.randomUUID() + "/verify", new HttpEntity<>(bearer(owner)), String.class).getStatusCode());
    }

    // helpers

    private ResponseEntity<PaymentResponseDTO> start(String token, UUID orderId) {
        return restTemplate.postForEntity("/orders/" + orderId + "/payments", new HttpEntity<>(bearer(token)), PaymentResponseDTO.class);
    }

    // error responses are ProblemDetail json, not a payment, so they are read as text
    private ResponseEntity<String> startRaw(String token, UUID orderId) {
        return restTemplate.postForEntity("/orders/" + orderId + "/payments", new HttpEntity<>(bearer(token)), String.class);
    }

    private PaymentResponseDTO verify(String token, UUID orderId, UUID paymentId) {
        ResponseEntity<PaymentResponseDTO> res = restTemplate.postForEntity("/orders/" + orderId + "/payments/" + paymentId + "/verify",
                new HttpEntity<>(bearer(token)), PaymentResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody();
    }

    private void fakeProviderResult(String token, String providerOrderId, boolean success, BigDecimal amountPaid) {
        Map<String, Object> body = new HashMap<>();
        body.put("success", success);
        body.put("amountPaid", amountPaid);
        ResponseEntity<Void> res = restTemplate.postForEntity("/payments/fake/" + providerOrderId + "/complete",
                new HttpEntity<>(body, bearer(token)), Void.class);
        assertEquals(HttpStatus.NO_CONTENT, res.getStatusCode());
    }

    private OrderResponseDTO myOrder(String token, UUID orderId) {
        return restTemplate.exchange("/orders/" + orderId, HttpMethod.GET, new HttpEntity<>(bearer(token)), OrderResponseDTO.class).getBody();
    }

    private OrderResponseDTO placeOrder(String customer, String price, int quantity) {
        Map<String, Object> product = new HashMap<>();
        product.put("title", "Payment Product " + UUID.randomUUID());
        product.put("description", "for payment test");
        product.put("price", new BigDecimal(price));
        product.put("stock", 100);
        product.put("category", Map.of("title", "Payment Category", "description", "for payment test"));
        UUID productId = restTemplate.postForEntity("/products", new HttpEntity<>(product, bearer(admin())), Product.class).getBody().getSysId();

        restTemplate.postForEntity("/cart/items", new HttpEntity<>(Map.of("productId", productId, "quantity", quantity), bearer(customer)), String.class);
        ResponseEntity<OrderResponseDTO> res = restTemplate.postForEntity("/orders",
                new HttpEntity<>(Map.of("shippingAddress", "12 MG Road, Pune"), bearer(customer)), OrderResponseDTO.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        return res.getBody();
    }

    private String newCustomer() {
        String email = "pay-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Pay Customer", "email", email, "password", "Customer@123"), String.class);
        return login(email, "Customer@123");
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
