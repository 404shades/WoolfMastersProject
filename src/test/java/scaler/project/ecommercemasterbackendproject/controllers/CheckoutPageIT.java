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
import org.springframework.jdbc.core.JdbcTemplate;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.models.Product;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// The app's own checkout page and its two public endpoints, with the fake provider.
// The payment id works like a payment link: no login, and nothing about the customer comes back
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CheckoutPageIT {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void startingAPaymentGivesALinkToTheCheckoutPage() {
        String customer = newCustomer();
        Map payment = startPayment(customer, placeOrder(customer).getOrderId());

        String url = (String) payment.get("checkoutUrl");
        assertNotNull(url);
        assertTrue(url.endsWith("/payments/checkout.html?payment=" + payment.get("paymentId")), url);
        assertTrue(url.startsWith("http://localhost:"), "built from the address the request came in on: " + url);
    }

    @Test
    void checkoutDetailsArePublicAndSayNothingAboutTheCustomer() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        Map payment = startPayment(customer, order.getOrderId());

        // no token
        ResponseEntity<String> raw = restTemplate.getForEntity("/payments/checkout/" + payment.get("paymentId"), String.class);
        assertEquals(HttpStatus.OK, raw.getStatusCode());
        for (String personal : new String[]{"@test.com", "MG Road", "email", "shippingAddress", "items"}) {
            assertFalse(raw.getBody().contains(personal), "checkout details must not contain " + personal);
        }

        Map checkout = restTemplate.getForEntity("/payments/checkout/" + payment.get("paymentId"), Map.class).getBody();
        assertEquals("CREATED", checkout.get("status"));
        assertEquals("PLACED", checkout.get("orderStatus"));
        assertEquals("FAKE", checkout.get("provider"));
        assertEquals("#" + order.getOrderId().toString().substring(0, 8).toUpperCase(), checkout.get("orderNumber"));
        // with its offset (Z or +05:30), so a browser in any time zone shows the right time
        assertTrue(((String) checkout.get("payBefore")).matches(".*(Z|[+-]\\d{2}:\\d{2})$"), String.valueOf(checkout.get("payBefore")));
        assertNotNull(((Map) checkout.get("checkoutData")).get("payUrl"), "payable, so the provider's data is there");
    }

    @Test
    void refreshAsksTheProviderAndTheOrderBecomesPaid() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        Map payment = startPayment(customer, order.getOrderId());
        String paymentId = (String) payment.get("paymentId");

        // not paid yet: refresh keeps it waiting
        Map waiting = restTemplate.postForEntity("/payments/checkout/" + paymentId + "/refresh", null, Map.class).getBody();
        assertEquals("CREATED", waiting.get("status"));

        // the customer pays on the provider's side
        restTemplate.postForEntity("/payments/fake/" + payment.get("providerOrderId") + "/complete",
                new HttpEntity<>(Map.of("success", true), bearer(customer)), Void.class);

        ResponseEntity<Map> paid = restTemplate.postForEntity("/payments/checkout/" + paymentId + "/refresh", null, Map.class);
        assertEquals(HttpStatus.OK, paid.getStatusCode());
        assertEquals("SUCCESS", paid.getBody().get("status"));
        assertEquals("PAID", paid.getBody().get("orderStatus"));
        assertEquals("PAID", myOrder(customer, order.getOrderId()).getStatus().name());

        // paid: nothing to open any more
        Map after = restTemplate.getForEntity("/payments/checkout/" + paymentId, Map.class).getBody();
        assertNull(after.get("checkoutData"));
    }

    @Test
    void anOrderPastItsTimeToPayCantBeOpenedAnyMore() {
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        Map payment = startPayment(customer, order.getOrderId());
        // started payment + 10 minutes grace are over too
        jdbcTemplate.update("update orders set created_at = localtimestamp - interval '41 minutes' where sys_id = ?", order.getOrderId());

        Map checkout = restTemplate.getForEntity("/payments/checkout/" + payment.get("paymentId"), Map.class).getBody();
        assertEquals("CREATED", checkout.get("status"));
        assertNull(checkout.get("checkoutData"));
    }

    @Test
    void unknownPaymentIsA404() {
        UUID unknown = UUID.randomUUID();
        assertEquals(HttpStatus.NOT_FOUND, restTemplate.getForEntity("/payments/checkout/" + unknown, String.class).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, restTemplate.postForEntity("/payments/checkout/" + unknown + "/refresh", null, String.class).getStatusCode());
    }

    @Test
    void thePageIsServedWithoutLogin() {
        ResponseEntity<String> page = restTemplate.getForEntity("/payments/checkout.html?payment=" + UUID.randomUUID(), String.class);
        assertEquals(HttpStatus.OK, page.getStatusCode());
        assertTrue(page.getHeaders().getContentType().toString().startsWith("text/html"));
        assertTrue(page.getBody().contains("/payments/checkout/"));
    }

    // helpers

    private OrderResponseDTO placeOrder(String customer) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Checkout Product " + UUID.randomUUID());
        body.put("description", "for checkout page test");
        body.put("price", 450);
        body.put("stock", 5);
        body.put("category", Map.of("title", "Checkout Category", "description", "x"));
        UUID productId = restTemplate.postForEntity("/products", new HttpEntity<>(body, bearer(login(adminEmail, adminPassword))), Product.class)
                .getBody().getSysId();
        assertEquals(HttpStatus.OK, restTemplate.postForEntity("/cart/items",
                new HttpEntity<>(Map.of("productId", productId, "quantity", 1), bearer(customer)), String.class).getStatusCode());
        ResponseEntity<OrderResponseDTO> res = restTemplate.postForEntity("/orders",
                new HttpEntity<>(Map.of("shippingAddress", "12 MG Road, Pune"), bearer(customer)), OrderResponseDTO.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        return res.getBody();
    }

    private Map startPayment(String customer, UUID orderId) {
        ResponseEntity<Map> res = restTemplate.postForEntity("/orders/" + orderId + "/payments", new HttpEntity<>(bearer(customer)), Map.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode(), String.valueOf(res.getBody()));
        return res.getBody();
    }

    private OrderResponseDTO myOrder(String token, UUID orderId) {
        return restTemplate.exchange("/orders/" + orderId, HttpMethod.GET, new HttpEntity<>(bearer(token)), OrderResponseDTO.class).getBody();
    }

    private String newCustomer() {
        String email = "checkout-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Checkout Customer", "email", email, "password", "Customer@123"), String.class);
        return login(email, "Customer@123");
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
