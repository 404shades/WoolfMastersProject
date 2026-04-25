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
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.models.Product;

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
class StockIT {

    private static final Map<String, String> ADDRESS = Map.of("shippingAddress", "12 MG Road, Pune");

    @Autowired
    private TestRestTemplate restTemplate;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void newProductWithoutStockCanNotBeAddedToCart() {
        UUID product = createProduct(admin(), null);
        assertEquals(0, stockOf(product));

        ResponseEntity<Map> res = addRaw(newCustomer(), product, 1);
        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertEquals("This product is out of stock", res.getBody().get("detail"));
    }

    @Test
    void sellerChangesStockButNeverBelowZero() {
        String seller = approvedVendor();
        UUID product = createProduct(seller, 5);

        assertEquals(15, changeStock(seller, product, 10).getBody().getStock());
        ResponseEntity<Map> tooMuch = restTemplate.exchange("/products/" + product + "/stock", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("change", -20), bearer(seller)), Map.class);
        assertEquals(HttpStatus.CONFLICT, tooMuch.getStatusCode());
        assertEquals(15, tooMuch.getBody().get("available"));
        assertEquals(0, changeStock(seller, product, -15).getBody().getStock());
    }

    @Test
    void onlyTheOwnerCanChangeStock() {
        UUID product = createProduct(approvedVendor(), 5);
        assertEquals(HttpStatus.FORBIDDEN, changeStock(approvedVendor(), product, 100).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, changeStock(newCustomer(), product, 100).getStatusCode());
        assertEquals(5, stockOf(product));
    }

    @Test
    void editingTheProductDoesNotOverwriteStock() {
        String seller = approvedVendor();
        UUID product = createProduct(seller, 7);

        Map<String, Object> edit = productBody(999);
        edit.put("title", "Edited title");
        restTemplate.exchange("/products/" + product, HttpMethod.PUT, new HttpEntity<>(edit, bearer(seller)), String.class);

        assertEquals(7, stockOf(product));
    }

    @Test
    void negativeStockOnCreateIsRejected() {
        ResponseEntity<String> res = restTemplate.postForEntity("/products", new HttpEntity<>(productBody(-1), bearer(admin())), String.class);
        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
    }

    @Test
    void cartCanNotAskForMoreThanIsLeft() {
        String customer = newCustomer();
        UUID product = createProduct(admin(), 3);

        ResponseEntity<Map> res = addRaw(customer, product, 4);
        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertEquals("Only 3 left in stock", res.getBody().get("detail"));
        assertEquals(HttpStatus.OK, addRaw(customer, product, 3).getStatusCode());
    }

    @Test
    void checkoutTakesStockAndCancelGivesItBack() {
        String customer = newCustomer();
        UUID product = createProduct(admin(), 10);
        addRaw(customer, product, 4);

        OrderResponseDTO order = restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(customer)), OrderResponseDTO.class).getBody();
        assertEquals(6, stockOf(product));

        restTemplate.exchange("/orders/" + order.getOrderId() + "/cancel", HttpMethod.POST, new HttpEntity<>(bearer(customer)), String.class);
        assertEquals(10, stockOf(product));
    }

    @Test
    void shortProductFailsCheckoutAndTakesNothingFromTheOthers() {
        String customer = newCustomer();
        UUID plenty = createProduct(admin(), 10);
        UUID scarce = createProduct(admin(), 2);
        addRaw(customer, plenty, 1);
        addRaw(customer, scarce, 2);

        // someone else buys one of the scarce ones while it sits in the cart
        String other = newCustomer();
        addRaw(other, scarce, 1);
        assertEquals(HttpStatus.CREATED, restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(other)), String.class).getStatusCode());

        CartResponseDTO cart = getCart(customer);
        assertFalse(cart.getItems().stream().filter(i -> i.getProductId().equals(scarce)).findFirst().orElseThrow().isAvailable());

        ResponseEntity<Map> res = restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(customer)), Map.class);
        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertEquals("out_of_stock", res.getBody().get("errorCode"));
        // rolled back as a whole: the other product's stock is untouched and the cart is kept
        assertEquals(10, stockOf(plenty));
        assertEquals(1, stockOf(scarce));
        assertEquals(2, getCart(customer).getItems().size());
    }

    @Test
    void twoBuyersForTheLastUnitOnlyOneGetsIt() throws Exception {
        UUID product = createProduct(admin(), 1);
        List<String> buyers = List.of(newCustomer(), newCustomer(), newCustomer());
        for (String buyer : buyers) {
            addRaw(buyer, product, 1);
        }

        ExecutorService pool = Executors.newFixedThreadPool(buyers.size());
        List<Future<ResponseEntity<String>>> results = new ArrayList<>();
        for (String buyer : buyers) {
            results.add(pool.submit(() -> restTemplate.postForEntity("/orders", new HttpEntity<>(ADDRESS, bearer(buyer)), String.class)));
        }
        int placed = 0;
        for (Future<ResponseEntity<String>> result : results) {
            if (result.get().getStatusCode() == HttpStatus.CREATED) {
                placed++;
            }
        }
        pool.shutdown();

        assertEquals(1, placed);
        assertEquals(0, stockOf(product));
    }

    // helpers

    private int stockOf(UUID productId) {
        return restTemplate.getForEntity("/products/" + productId, Product.class).getBody().getStock();
    }

    private ResponseEntity<Product> changeStock(String token, UUID productId, int change) {
        return restTemplate.exchange("/products/" + productId + "/stock", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("change", change), bearer(token)), Product.class);
    }

    private ResponseEntity<Map> addRaw(String token, UUID productId, int quantity) {
        return restTemplate.postForEntity("/cart/items",
                new HttpEntity<>(Map.of("productId", productId, "quantity", quantity), bearer(token)), Map.class);
    }

    private CartResponseDTO getCart(String token) {
        return restTemplate.exchange("/cart", HttpMethod.GET, new HttpEntity<>(bearer(token)), CartResponseDTO.class).getBody();
    }

    private Map<String, Object> productBody(Integer stock) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Stock Product " + UUID.randomUUID());
        body.put("description", "for stock test");
        body.put("price", 10.0);
        body.put("category", Map.of("title", "Stock Category", "description", "for stock test"));
        if (stock != null) {
            body.put("stock", stock);
        }
        return body;
    }

    private UUID createProduct(String token, Integer stock) {
        ResponseEntity<Product> res = restTemplate.postForEntity("/products", new HttpEntity<>(productBody(stock), bearer(token)), Product.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody().getSysId();
    }

    private String newCustomer() {
        String email = "stock-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Stock Customer", "email", email, "password", "Customer@123"), String.class);
        return login(email, "Customer@123");
    }

    private String approvedVendor() {
        String email = "stock-vendor-" + UUID.randomUUID() + "@test.com";
        Map<String, Object> signUp = Map.of("name", "Stock Vendor", "email", email, "password", "Vendor@123",
                "vendorProfile", Map.of("businessName", "Stock Shop", "pickupAddress", "Warehouse 1"));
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
