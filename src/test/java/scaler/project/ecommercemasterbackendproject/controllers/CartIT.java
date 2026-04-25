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
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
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
class CartIT {

    private static final String PASSWORD = "Customer@123";

    @Autowired
    private TestRestTemplate restTemplate;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void newCustomerHasEmptyCart() {
        CartResponseDTO cart = getCart(newCustomer());
        assertTrue(cart.getItems().isEmpty());
        assertEquals(0, cart.getTotalQuantity());
        assertEquals(new BigDecimal("0.00"), cart.getTotalPrice());
    }

    @Test
    void addingSameProductAddsToQuantityAndTotalsAreExact() {
        String customer = newCustomer();
        // 0.1 and 0.2 are the classic double rounding problem
        UUID cheap = createProduct(0.1);
        UUID other = createProduct(0.2);

        add(customer, cheap, 2);
        add(customer, cheap, 1);
        CartResponseDTO cart = add(customer, other, 1);

        assertEquals(2, cart.getItems().size());
        assertEquals(3, cart.getItems().get(0).getQuantity());
        assertEquals(new BigDecimal("0.30"), cart.getItems().get(0).getLineTotal());
        assertEquals(4, cart.getTotalQuantity());
        assertEquals(new BigDecimal("0.50"), cart.getTotalPrice());
    }

    @Test
    void quantityRulesAreChecked() {
        String customer = newCustomer();
        UUID product = createProduct(10.0);

        add(customer, product, 9);
        // 9 + 2 is over the limit of 10
        assertEquals(HttpStatus.BAD_REQUEST, addRaw(customer, product, 2).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, addRaw(customer, product, 0).getStatusCode());

        CartResponseDTO updated = setQuantity(customer, product, 4).getBody();
        assertEquals(4, updated.getItems().get(0).getQuantity());
        assertEquals(new BigDecimal("40.00"), updated.getTotalPrice());

        assertEquals(HttpStatus.BAD_REQUEST, setQuantity(customer, product, 11).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, setQuantity(customer, createProduct(1.0), 1).getStatusCode());
    }

    @Test
    void unknownProductIs404() {
        assertEquals(HttpStatus.NOT_FOUND, addRaw(newCustomer(), UUID.randomUUID(), 1).getStatusCode());
    }

    @Test
    void productWithoutPriceCanNotBeAdded() {
        assertEquals(HttpStatus.BAD_REQUEST, addRaw(newCustomer(), createProduct(null), 1).getStatusCode());
    }

    @Test
    void removeAndClear() {
        String customer = newCustomer();
        UUID first = createProduct(5.0);
        UUID second = createProduct(7.0);
        add(customer, first, 1);
        add(customer, second, 1);

        CartResponseDTO afterRemove = restTemplate.exchange("/cart/items/" + first, HttpMethod.DELETE,
                new HttpEntity<>(bearer(customer)), CartResponseDTO.class).getBody();
        assertEquals(1, afterRemove.getItems().size());
        assertEquals(second, afterRemove.getItems().get(0).getProductId());

        // removing again is not an error
        assertEquals(HttpStatus.OK, restTemplate.exchange("/cart/items/" + first, HttpMethod.DELETE,
                new HttpEntity<>(bearer(customer)), String.class).getStatusCode());

        assertEquals(HttpStatus.NO_CONTENT, restTemplate.exchange("/cart", HttpMethod.DELETE,
                new HttpEntity<>(bearer(customer)), String.class).getStatusCode());
        assertTrue(getCart(customer).getItems().isEmpty());
    }

    @Test
    void eachCustomerSeesOnlyTheirOwnCart() {
        String first = newCustomer();
        String second = newCustomer();
        add(first, createProduct(3.0), 2);

        assertEquals(1, getCart(first).getItems().size());
        assertTrue(getCart(second).getItems().isEmpty());
    }

    @Test
    void deletedProductLeavesTheCart() {
        String customer = newCustomer();
        UUID product = createProduct(8.0);
        add(customer, product, 1);

        restTemplate.exchange("/products/" + product, HttpMethod.DELETE, new HttpEntity<>(bearer(adminToken())), String.class);
        assertTrue(getCart(customer).getItems().isEmpty());
    }

    @Test
    void vendorCanNotBuyOwnProduct() {
        String email = "seller-" + UUID.randomUUID() + "@test.com";
        Map<String, Object> signUp = Map.of("name", "Seller", "email", email, "password", "Vendor@123",
                "vendorProfile", Map.of("businessName", "Seller Shop", "pickupAddress", "Test Address"));
        UserResponseDTO vendor = restTemplate.postForEntity("/auth/signup/vendor", signUp, UserResponseDTO.class).getBody();
        restTemplate.exchange("/admin/vendors/" + vendor.getSysId() + "/approve", HttpMethod.PATCH,
                new HttpEntity<>(bearer(adminToken())), String.class);
        String vendorToken = login(email, "Vendor@123");

        UUID own = createProduct(vendorToken, 20.0);
        assertEquals(HttpStatus.BAD_REQUEST, addRaw(vendorToken, own, 1).getStatusCode());
        // but a vendor can still buy from others
        assertEquals(HttpStatus.OK, addRaw(vendorToken, createProduct(15.0), 1).getStatusCode());
    }

    @Test
    void onlyCustomersHaveACart() {
        assertEquals(HttpStatus.UNAUTHORIZED, restTemplate.getForEntity("/cart", String.class).getStatusCode());
        // admin has no CUSTOMER role
        assertEquals(HttpStatus.FORBIDDEN, restTemplate.exchange("/cart", HttpMethod.GET,
                new HttpEntity<>(bearer(adminToken())), String.class).getStatusCode());
    }

    @Test
    void parallelAddsDoNotLoseUpdates() throws Exception {
        String customer = newCustomer();
        UUID product = createProduct(1.0);
        // the cart exists before the parallel part, so only the row lock is tested
        add(customer, product, 1);

        ExecutorService pool = Executors.newFixedThreadPool(5);
        List<Future<ResponseEntity<String>>> results = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            results.add(pool.submit(() -> addRaw(customer, product, 1)));
        }
        for (Future<ResponseEntity<String>> result : results) {
            assertEquals(HttpStatus.OK, result.get().getStatusCode());
        }
        pool.shutdown();

        assertEquals(6, getCart(customer).getItems().get(0).getQuantity());
    }

    private String newCustomer() {
        String email = "cart-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Cart Customer", "email", email, "password", PASSWORD), String.class);
        return login(email, PASSWORD);
    }

    private UUID createProduct(Double price) {
        return createProduct(adminToken(), price);
    }

    private UUID createProduct(String token, Double price) {
        Map<String, Object> request = new HashMap<>();
        request.put("title", "Cart Product " + UUID.randomUUID());
        request.put("description", "for cart test");
        request.put("price", price);
        request.put("stock", 100);
        request.put("category", Map.of("title", "Cart Category", "description", "for cart test"));
        ResponseEntity<Product> res = restTemplate.postForEntity("/products", new HttpEntity<>(request, bearer(token)), Product.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody().getSysId();
    }

    private CartResponseDTO add(String token, UUID productId, int quantity) {
        ResponseEntity<CartResponseDTO> res = restTemplate.postForEntity("/cart/items",
                new HttpEntity<>(Map.of("productId", productId, "quantity", quantity), bearer(token)), CartResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody();
    }

    private ResponseEntity<String> addRaw(String token, UUID productId, int quantity) {
        return restTemplate.postForEntity("/cart/items",
                new HttpEntity<>(Map.of("productId", productId, "quantity", quantity), bearer(token)), String.class);
    }

    private ResponseEntity<CartResponseDTO> setQuantity(String token, UUID productId, int quantity) {
        return restTemplate.exchange("/cart/items/" + productId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("quantity", quantity), bearer(token)), CartResponseDTO.class);
    }

    private CartResponseDTO getCart(String token) {
        ResponseEntity<CartResponseDTO> res = restTemplate.exchange("/cart", HttpMethod.GET,
                new HttpEntity<>(bearer(token)), CartResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody();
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
