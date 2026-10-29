package scaler.project.ecommercemasterbackendproject.payments;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.PaymentResponseDTO;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.Product;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;


@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"scheduling.enabled=true", "payment.reconcile.cron=0 0 0 1 1 *",
                "outbox.relay.cron=-", "outbox.cleanup.cron=-", "order.expiry.cron=-"})
class PaymentReconcilerLockIT {

    @Autowired
    private PaymentReconciler paymentReconciler;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TestRestTemplate restTemplate;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void aSecondRunWhileTheLockIsHeldIsSkipped() {
        // first run takes the lock and keeps it at least 30 seconds
        paymentReconciler.reconcile();
        // usingDbTime stores the lock times in UTC, so compare with UTC "now" as well
        Map<String, Object> lock = jdbcTemplate.queryForMap(
                "select locked_by, lock_until > timezone('utc', now()) as held from shedlock where name = 'paymentReconciler'");
        assertEquals(true, lock.get("held"));
        assertNotNull(lock.get("locked_by"));

        // a payment that is paid at the provider, but nobody told us (no webhook, no verify)
        String customer = newCustomer();
        OrderResponseDTO order = placeOrder(customer);
        PaymentResponseDTO payment = restTemplate.postForEntity("/orders/" + order.getOrderId() + "/payments",
                new HttpEntity<>(bearer(customer)), PaymentResponseDTO.class).getBody();
        restTemplate.postForEntity("/payments/fake/" + payment.getProviderOrderId() + "/complete",
                new HttpEntity<>(Map.of("success", true), bearer(customer)), Void.class);
        jdbcTemplate.update("update payments set created_at = ? where sys_id = ?", LocalDateTime.now().minusMinutes(10), payment.getPaymentId());

        // like a second app instance starting the same cron run: the lock is taken, so it skips
        paymentReconciler.reconcile();
        assertEquals(OrderStatus.PLACED, myOrder(customer, order.getOrderId()).getStatus());

        // the lock time is over, the next run does the work
        jdbcTemplate.update("update shedlock set lock_until = timezone('utc', now()) - interval '1 second' where name = 'paymentReconciler'");
        paymentReconciler.reconcile();
        assertEquals(OrderStatus.PAID, myOrder(customer, order.getOrderId()).getStatus());
    }

    private OrderResponseDTO myOrder(String token, UUID orderId) {
        return restTemplate.exchange("/orders/" + orderId, HttpMethod.GET, new HttpEntity<>(bearer(token)), OrderResponseDTO.class).getBody();
    }

    private OrderResponseDTO placeOrder(String customer) {
        Map<String, Object> product = new HashMap<>();
        product.put("title", "Cron Product " + UUID.randomUUID());
        product.put("description", "for cron test");
        product.put("price", new BigDecimal("99.00"));
        product.put("stock", 10);
        product.put("category", Map.of("title", "Cron Category", "description", "for cron test"));
        UUID productId = restTemplate.postForEntity("/products", new HttpEntity<>(product, bearer(login(adminEmail, adminPassword))), Product.class)
                .getBody().getSysId();
        restTemplate.postForEntity("/cart/items", new HttpEntity<>(Map.of("productId", productId, "quantity", 1), bearer(customer)), String.class);
        return restTemplate.postForEntity("/orders", new HttpEntity<>(Map.of("shippingAddress", "12 MG Road, Pune"), bearer(customer)),
                OrderResponseDTO.class).getBody();
    }

    private String newCustomer() {
        String email = "cron-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Cron Customer", "email", email, "password", "Customer@123"), String.class);
        return login(email, "Customer@123");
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
