package scaler.project.ecommercemasterbackendproject.configs;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.repositories.UserRepository;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

// The demo shop for reviewers: an approved seller and a catalog, only when switched on
class DemoDataSeederIT {

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
            "demo.data.enabled=true",
            "demo.seller.email=demo-seller-it@ecommerce.com",
            "demo.seller.password=Demo-Seller-Pass-123"})
    class WhenSwitchedOn {

        @Autowired
        private TestRestTemplate restTemplate;

        @Autowired
        private DemoDataSeeder seeder;

        @Test
        void theDemoSellerIsApprovedAndSellsTheCatalog() {
            String seller = login("demo-seller-it@ecommerce.com", "Demo-Seller-Pass-123");

            Map profile = get(seller, "/users/me/vendor-profile", Map.class).getBody();
            assertEquals("APPROVED", profile.get("status"));
            List<?> mine = get(seller, "/products/my", List.class).getBody();
            assertEquals(10, mine.size());

            // anyone can find the products in the catalog
            Map page = restTemplate.getForEntity("/products?q=Wireless Earbuds", Map.class).getBody();
            assertTrue(((Number) page.get("totalItems")).intValue() >= 1);
        }

        @Test
        void runningAgainCreatesNothingTwice() throws Exception {
            seeder.run();
            seeder.run();

            String seller = login("demo-seller-it@ecommerce.com", "Demo-Seller-Pass-123");
            assertEquals(10, get(seller, "/products/my", List.class).getBody().size());
        }

        private String login(String email, String password) {
            ResponseEntity<LoginResponseDTO> res = restTemplate.postForEntity("/auth/login",
                    Map.of("email", email, "password", password), LoginResponseDTO.class);
            assertEquals(HttpStatus.OK, res.getStatusCode());
            return res.getBody().getAccessToken();
        }

        private <T> ResponseEntity<T> get(String token, String path, Class<T> type) {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), type);
        }
    }

    @Nested
    @SpringBootTest(properties = {
            "demo.data.enabled=true",
            "demo.seller.email=demo-seller-placeholder@ecommerce.com",
            "demo.seller.password=not-configured"})
    class WithThePlaceholderPassword {

        @Autowired
        private UserRepository userRepository;

        @Test
        void nothingIsCreated() {
            assertFalse(userRepository.existsByEmail("demo-seller-placeholder@ecommerce.com"));
        }
    }

    // off by default (and in every other test)
    @Nested
    @SpringBootTest
    class WhenSwitchedOff {

        @Autowired
        private org.springframework.context.ApplicationContext context;

        @Test
        void theSeederDoesNotExist() {
            assertTrue(context.getBeansOfType(DemoDataSeeder.class).isEmpty());
        }
    }
}
