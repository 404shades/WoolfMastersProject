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
import scaler.project.ecommercemasterbackendproject.dtos.CartResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.OrderItemResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.VendorOrderItemResponseDTO;
import scaler.project.ecommercemasterbackendproject.models.OrderItemStatus;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.Product;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderIT {

    private static final String ADDRESS = "12 MG Road, Pune";

    @Autowired
    private TestRestTemplate restTemplate;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void checkoutCopiesPricesAndEmptiesTheCart() {
        String customer = newCustomer();
        UUID first = createProduct(adminToken(), "199.99");
        UUID second = createProduct(adminToken(), "0.10");
        addToCart(customer, first, 2);
        addToCart(customer, second, 3);

        OrderResponseDTO order = checkout(customer, ADDRESS);
        assertEquals(OrderStatus.PLACED, order.getStatus());
        assertEquals(new BigDecimal("400.28"), order.getTotalAmount());
        assertEquals(ADDRESS, order.getShippingAddress());
        assertEquals(2, order.getItems().size());
        assertTrue(order.getItems().stream().allMatch(i -> i.getStatus() == OrderItemStatus.PENDING));
        assertTrue(getCart(customer).getItems().isEmpty());

        // the price changes later, the order keeps what was paid
        Map<String, Object> update = productBody("Price changed", "999.00");
        restTemplate.exchange("/products/" + first, HttpMethod.PUT, new HttpEntity<>(update, bearer(adminToken())), String.class);
        OrderResponseDTO again = get(customer, "/orders/" + order.getOrderId(), OrderResponseDTO.class).getBody();
        assertEquals(new BigDecimal("400.28"), again.getTotalAmount());
        assertEquals(new BigDecimal("199.99"), item(again, first).getUnitPrice());

        List<?> history = get(customer, "/orders", List.class).getBody();
        assertEquals(1, history.size());
    }

    @Test
    void emptyCartAndMissingAddressAreRejected() {
        String customer = newCustomer();
        assertEquals("cart_empty", checkoutRaw(customer, ADDRESS).getBody().get("errorCode"));

        addToCart(customer, createProduct(adminToken(), "10.00"), 1);
        assertEquals("address_required", checkoutRaw(customer, null).getBody().get("errorCode"));

        // the default address from the profile is used when the request has none
        restTemplate.exchange("/users/me/customer-profile", HttpMethod.PUT,
                new HttpEntity<>(Map.of("defaultAddress", "Default Street 5"), bearer(customer)), String.class);
        assertEquals("Default Street 5", checkout(customer, null).getShippingAddress());
    }

    @Test
    void doubleClickPlacesOnlyOneOrder() throws Exception {
        String customer = newCustomer();
        addToCart(customer, createProduct(adminToken(), "50.00"), 1);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<ResponseEntity<Map>>> results = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            results.add(pool.submit(() -> checkoutRaw(customer, ADDRESS)));
        }
        List<HttpStatus> statuses = new ArrayList<>();
        for (Future<ResponseEntity<Map>> result : results) {
            statuses.add((HttpStatus) result.get().getStatusCode());
        }
        pool.shutdown();

        assertTrue(statuses.contains(HttpStatus.CREATED));
        assertTrue(statuses.contains(HttpStatus.BAD_REQUEST));
        assertEquals(1, get(customer, "/orders", List.class).getBody().size());
    }

    @Test
    void customersOnlySeeAndCancelTheirOwnOrders() {
        String owner = newCustomer();
        String other = newCustomer();
        addToCart(owner, createProduct(adminToken(), "20.00"), 1);
        UUID orderId = checkout(owner, ADDRESS).getOrderId();

        assertEquals(HttpStatus.NOT_FOUND, get(other, "/orders/" + orderId, String.class).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, cancel(other, orderId).getStatusCode());
        assertTrue(get(other, "/orders", List.class).getBody().isEmpty());

        ResponseEntity<OrderResponseDTO> cancelled = restTemplate.exchange("/orders/" + orderId + "/cancel", HttpMethod.POST,
                new HttpEntity<>(bearer(owner)), OrderResponseDTO.class);
        assertEquals(OrderStatus.CANCELLED, cancelled.getBody().getStatus());
        assertEquals(OrderItemStatus.CANCELLED, cancelled.getBody().getItems().get(0).getStatus());
        assertEquals(HttpStatus.CONFLICT, cancel(owner, orderId).getStatusCode());
    }

    @Test
    void eachSellerShipsOwnItemsAndOrderCompletesWhenAllDelivered() {
        String vendorA = approvedVendor();
        String vendorB = approvedVendor();
        UUID productA = createProduct(vendorA, "100.00");
        UUID productB = createProduct(vendorB, "30.00");

        String customer = newCustomer();
        addToCart(customer, productA, 1);
        addToCart(customer, productB, 2);
        OrderResponseDTO order = checkout(customer, ADDRESS);
        UUID itemA = item(order, productA).getItemId();
        UUID itemB = item(order, productB).getItemId();

        // not paid yet, so nothing can be shipped
        assertEquals(HttpStatus.CONFLICT, move(vendorA, itemA, "ship").getStatusCode());
        payWithFakeProvider(customer, order.getOrderId());

        // a seller sees only their own item, with what they need to ship it
        List<VendorOrderItemResponseDTO> aItems = vendorItems(vendorA);
        assertEquals(1, aItems.size());
        assertEquals(itemA, aItems.get(0).getItemId());
        assertEquals(ADDRESS, aItems.get(0).getShippingAddress());

        assertEquals(HttpStatus.NOT_FOUND, move(vendorB, itemA, "ship").getStatusCode());
        assertEquals(HttpStatus.CONFLICT, move(vendorA, itemA, "deliver").getStatusCode());
        assertEquals(HttpStatus.OK, move(vendorA, itemA, "ship").getStatusCode());
        assertEquals(HttpStatus.CONFLICT, move(vendorA, itemA, "ship").getStatusCode());

        // something is shipped, so the customer can't cancel any more
        assertEquals(HttpStatus.CONFLICT, cancel(customer, order.getOrderId()).getStatusCode());

        assertEquals(HttpStatus.OK, move(vendorA, itemA, "deliver").getStatusCode());
        assertEquals(OrderStatus.PAID, myOrder(customer, order.getOrderId()).getStatus());

        move(vendorB, itemB, "ship");
        move(vendorB, itemB, "deliver");
        OrderResponseDTO done = myOrder(customer, order.getOrderId());
        assertEquals(OrderStatus.COMPLETED, done.getStatus());
        assertTrue(done.getItems().stream().allMatch(i -> i.getStatus() == OrderItemStatus.DELIVERED));
    }

    @Test
    void cancelledOrderCanNotBeShipped() {
        String vendor = approvedVendor();
        UUID product = createProduct(vendor, "15.00");
        String customer = newCustomer();
        addToCart(customer, product, 1);
        OrderResponseDTO order = checkout(customer, ADDRESS);
        cancel(customer, order.getOrderId());

        assertEquals(HttpStatus.CONFLICT, move(vendor, item(order, product).getItemId(), "ship").getStatusCode());
    }

    @Test
    void orderKeepsItsItemsWhenProductIsDeleted() {
        String customer = newCustomer();
        UUID product = createProduct(adminToken(), "75.50");
        addToCart(customer, product, 2);
        OrderResponseDTO order = checkout(customer, ADDRESS);

        restTemplate.exchange("/products/" + product, HttpMethod.DELETE, new HttpEntity<>(bearer(adminToken())), String.class);

        OrderItemResponseDTO kept = myOrder(customer, order.getOrderId()).getItems().get(0);
        assertNull(kept.getProductId());
        assertEquals(new BigDecimal("75.50"), kept.getUnitPrice());
        assertEquals(new BigDecimal("151.00"), kept.getLineTotal());
    }

    @Test
    void rolesAreChecked() {
        String customer = newCustomer();
        assertEquals(HttpStatus.UNAUTHORIZED, restTemplate.getForEntity("/orders", String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, get(adminToken(), "/orders", String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, get(customer, "/vendor/order-items", String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, get(customer, "/admin/orders", String.class).getStatusCode());
        assertEquals(HttpStatus.OK, get(adminToken(), "/admin/orders?status=PLACED", String.class).getStatusCode());
    }

    // helpers

    private OrderItemResponseDTO item(OrderResponseDTO order, UUID productId) {
        return order.getItems().stream().filter(i -> productId.equals(i.getProductId())).findFirst().orElseThrow();
    }

    // start a payment, "pay" on the fake provider's side, then verify it like the frontend would
    private void payWithFakeProvider(String token, UUID orderId) {
        Map payment = restTemplate.postForEntity("/orders/" + orderId + "/payments",
                new HttpEntity<>(bearer(token)), Map.class).getBody();
        restTemplate.postForEntity("/payments/fake/" + payment.get("providerOrderId") + "/complete",
                new HttpEntity<>(Map.of("success", true), bearer(token)), Void.class);
        restTemplate.postForEntity("/orders/" + orderId + "/payments/" + payment.get("paymentId") + "/verify",
                new HttpEntity<>(bearer(token)), Map.class);
    }

    private OrderResponseDTO checkout(String token, String address) {
        ResponseEntity<OrderResponseDTO> res = restTemplate.postForEntity("/orders",
                new HttpEntity<>(address == null ? Map.of() : Map.of("shippingAddress", address), bearer(token)), OrderResponseDTO.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        return res.getBody();
    }

    private ResponseEntity<Map> checkoutRaw(String token, String address) {
        return restTemplate.postForEntity("/orders",
                new HttpEntity<>(address == null ? Map.of() : Map.of("shippingAddress", address), bearer(token)), Map.class);
    }

    private OrderResponseDTO myOrder(String token, UUID orderId) {
        return get(token, "/orders/" + orderId, OrderResponseDTO.class).getBody();
    }

    private ResponseEntity<String> cancel(String token, UUID orderId) {
        return restTemplate.exchange("/orders/" + orderId + "/cancel", HttpMethod.POST, new HttpEntity<>(bearer(token)), String.class);
    }

    private ResponseEntity<String> move(String token, UUID itemId, String action) {
        return restTemplate.exchange("/vendor/order-items/" + itemId + "/" + action, HttpMethod.PATCH,
                new HttpEntity<>(bearer(token)), String.class);
    }

    private List<VendorOrderItemResponseDTO> vendorItems(String token) {
        return List.of(get(token, "/vendor/order-items", VendorOrderItemResponseDTO[].class).getBody());
    }

    private <T> ResponseEntity<T> get(String token, String path, Class<T> type) {
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(token)), type);
    }

    private void addToCart(String token, UUID productId, int quantity) {
        ResponseEntity<CartResponseDTO> res = restTemplate.postForEntity("/cart/items",
                new HttpEntity<>(Map.of("productId", productId, "quantity", quantity), bearer(token)), CartResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
    }

    private CartResponseDTO getCart(String token) {
        return get(token, "/cart", CartResponseDTO.class).getBody();
    }

    private Map<String, Object> productBody(String title, String price) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("description", "for order test");
        body.put("price", new BigDecimal(price));
        body.put("stock", 100);
        body.put("category", Map.of("title", "Order Category", "description", "for order test"));
        return body;
    }

    private UUID createProduct(String token, String price) {
        ResponseEntity<Product> res = restTemplate.postForEntity("/products",
                new HttpEntity<>(productBody("Order Product " + UUID.randomUUID(), price), bearer(token)), Product.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody().getSysId();
    }

    private String newCustomer() {
        String email = "order-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Order Customer", "email", email, "password", "Customer@123"), String.class);
        return login(email, "Customer@123");
    }

    private String approvedVendor() {
        String email = "order-vendor-" + UUID.randomUUID() + "@test.com";
        Map<String, Object> signUp = Map.of("name", "Order Vendor", "email", email, "password", "Vendor@123",
                "vendorProfile", Map.of("businessName", "Order Shop", "pickupAddress", "Warehouse 1"));
        UserResponseDTO vendor = restTemplate.postForEntity("/auth/signup/vendor", signUp, UserResponseDTO.class).getBody();
        restTemplate.exchange("/admin/vendors/" + vendor.getSysId() + "/approve", HttpMethod.PATCH,
                new HttpEntity<>(bearer(adminToken())), String.class);
        return login(email, "Vendor@123");
    }

    private String adminToken() {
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
