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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.services.OrderExpiryJob;
import scaler.project.ecommercemasterbackendproject.services.PaymentService;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

// Unpaid orders are closed after order.payment-timeout (30 minutes) and their stock released.
// The job is off in tests, each test makes an order "old" by moving its created_at back and
// runs the job itself
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderExpiryIT {

    private static final Map<String, String> ADDRESS = Map.of("shippingAddress", "12 MG Road, Pune");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private OrderExpiryJob orderExpiryJob;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private PaymentService paymentService;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void unpaidOrderExpiresAfterTheTimeToPayAndItsStockComesBack() {
        String customer = newCustomer();
        UUID product = createProduct(3);
        OrderResponseDTO order = buy(customer, product, 2);
        assertEquals(1, stockOf(product));

        makeOld(order.getOrderId(), 31);
        orderExpiryJob.expireUnpaidOrders();

        OrderResponseDTO expired = myOrder(customer, order.getOrderId());
        assertEquals("EXPIRED", expired.getStatus().name());
        assertEquals("CANCELLED", expired.getItems().get(0).getStatus().name());
        assertEquals(3, stockOf(product));
        // the customer is told, through the outbox
        assertEquals(List.of("ORDER_PLACED", "ORDER_EXPIRED"), eventTypes(order.getOrderId()));
    }

    @Test
    void orderStillInsideTheTimeToPayIsLeftAlone() {
        String customer = newCustomer();
        UUID product = createProduct(3);
        OrderResponseDTO order = buy(customer, product, 1);

        makeOld(order.getOrderId(), 29);
        orderExpiryJob.expireUnpaidOrders();

        assertEquals("PLACED", myOrder(customer, order.getOrderId()).getStatus().name());
        assertEquals(2, stockOf(product));
    }

    @Test
    void startedPaymentGetsTheGraceTimeBeforeTheOrderExpires() {
        String customer = newCustomer();
        UUID product = createProduct(3);
        OrderResponseDTO order = buy(customer, product, 1);
        startPayment(customer, order.getOrderId());

        // past the 30 minutes, but the customer may still be on the payment page (10 minutes grace)
        makeOld(order.getOrderId(), 35);
        orderExpiryJob.expireUnpaidOrders();
        assertEquals("PLACED", myOrder(customer, order.getOrderId()).getStatus().name());

        // grace is over too, the provider still says not paid
        makeOld(order.getOrderId(), 41);
        orderExpiryJob.expireUnpaidOrders();
        assertEquals("EXPIRED", myOrder(customer, order.getOrderId()).getStatus().name());
        assertEquals(3, stockOf(product));
    }

    @Test
    void moneyThatArrivedWithoutAWebhookMakesTheOrderPaidInsteadOfExpired() {
        String customer = newCustomer();
        UUID product = createProduct(3);
        OrderResponseDTO order = buy(customer, product, 1);
        Map payment = startPayment(customer, order.getOrderId());
        // paid at the provider, but no verify and no webhook reached us
        restTemplate.postForEntity("/payments/fake/" + payment.get("providerOrderId") + "/complete",
                new HttpEntity<>(Map.of("success", true), bearer(customer)), Void.class);

        makeOld(order.getOrderId(), 41);
        orderExpiryJob.expireUnpaidOrders();

        assertEquals("PAID", myOrder(customer, order.getOrderId()).getStatus().name());
        assertEquals(2, stockOf(product));
        assertEquals(List.of("ORDER_PLACED", "ORDER_PAID"), eventTypes(order.getOrderId()));
    }

    @Test
    void providerDownMeansTheOrderIsNotExpiredOnAGuess() throws Exception {
        String customer = newCustomer();
        UUID product = createProduct(3);
        OrderResponseDTO order = buy(customer, product, 1);
        startPayment(customer, order.getOrderId());
        doThrow(new PaymentGatewayException("Could not reach the provider")).when(paymentService).refreshPayment(any());

        makeOld(order.getOrderId(), 41);
        orderExpiryJob.expireUnpaidOrders();

        assertEquals("PLACED", myOrder(customer, order.getOrderId()).getStatus().name());
        assertEquals(2, stockOf(product));
    }

    @Test
    void noNewPaymentAfterTheTimeToPay() {
        String customer = newCustomer();
        OrderResponseDTO order = buy(customer, createProduct(3), 1);
        makeOld(order.getOrderId(), 31);

        ResponseEntity<Map> res = restTemplate.postForEntity("/orders/" + order.getOrderId() + "/payments",
                new HttpEntity<>(bearer(customer)), Map.class);
        assertEquals(HttpStatus.CONFLICT, res.getStatusCode());
        assertEquals("The time to pay for this order is over, please place the order again", res.getBody().get("detail"));
    }

    @Test
    void expiredOrderCanNotBeCancelledOrPaid() {
        String customer = newCustomer();
        UUID product = createProduct(3);
        OrderResponseDTO order = buy(customer, product, 1);
        makeOld(order.getOrderId(), 31);
        orderExpiryJob.expireUnpaidOrders();

        assertEquals(HttpStatus.CONFLICT, restTemplate.postForEntity("/orders/" + order.getOrderId() + "/cancel",
                new HttpEntity<>(bearer(customer)), String.class).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, restTemplate.postForEntity("/orders/" + order.getOrderId() + "/payments",
                new HttpEntity<>(bearer(customer)), String.class).getStatusCode());
        // and the stock was given back once, not twice
        assertEquals(3, stockOf(product));
    }

    @Test
    void cancelAndExpiryAtTheSameMomentGiveTheStockBackOnce() throws Exception {
        for (int round = 0; round < 5; round++) {
            String customer = newCustomer();
            UUID product = createProduct(5);
            OrderResponseDTO order = buy(customer, product, 2);
            makeOld(order.getOrderId(), 31);

            ExecutorService pool = Executors.newFixedThreadPool(2);
            Future<?> expiry = pool.submit(() -> orderExpiryJob.expireUnpaidOrders());
            Future<?> cancel = pool.submit(() -> restTemplate.postForEntity("/orders/" + order.getOrderId() + "/cancel",
                    new HttpEntity<>(bearer(customer)), String.class));
            expiry.get();
            cancel.get();
            pool.shutdown();

            assertEquals(5, stockOf(product), "round " + round);
            String status = myOrder(customer, order.getOrderId()).getStatus().name();
            assertTrue(status.equals("EXPIRED") || status.equals("CANCELLED"), status);
        }
    }

    // helpers

    // created_at can't be changed through JPA (updatable = false), so straight in the database
    private void makeOld(UUID orderId, int minutes) {
        jdbcTemplate.update("update orders set created_at = localtimestamp - make_interval(mins => ?) where sys_id = ?", minutes, orderId);
    }

    private List<String> eventTypes(UUID orderId) {
        return jdbcTemplate.queryForList("select event_type from outbox_events where aggregate_id = ? order by created_at", String.class, orderId);
    }

    private OrderResponseDTO buy(String token, UUID productId, int quantity) {
        assertEquals(HttpStatus.OK, restTemplate.postForEntity("/cart/items",
                new HttpEntity<>(Map.of("productId", productId, "quantity", quantity), bearer(token)), String.class).getStatusCode());
        ResponseEntity<OrderResponseDTO> res = restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(token)), OrderResponseDTO.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        return res.getBody();
    }

    private Map startPayment(String token, UUID orderId) {
        ResponseEntity<Map> res = restTemplate.postForEntity("/orders/" + orderId + "/payments", new HttpEntity<>(bearer(token)), Map.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode(), String.valueOf(res.getBody()));
        return res.getBody();
    }

    private OrderResponseDTO myOrder(String token, UUID orderId) {
        return restTemplate.exchange("/orders/" + orderId, HttpMethod.GET, new HttpEntity<>(bearer(token)), OrderResponseDTO.class).getBody();
    }

    private int stockOf(UUID productId) {
        return restTemplate.getForEntity("/products/" + productId, Product.class).getBody().getStock();
    }

    private UUID createProduct(int stock) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Expiry Product " + UUID.randomUUID());
        body.put("description", "for expiry test");
        body.put("price", 250);
        body.put("stock", stock);
        body.put("category", Map.of("title", "Expiry Category", "description", "for expiry test"));
        ResponseEntity<Product> res = restTemplate.postForEntity("/products", new HttpEntity<>(body, bearer(admin())), Product.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody().getSysId();
    }

    private String newCustomer() {
        String email = "expiry-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Expiry Customer", "email", email, "password", "Customer@123"), String.class);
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
