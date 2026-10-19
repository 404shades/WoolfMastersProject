package scaler.project.ecommercemasterbackendproject.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.models.Product;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// Other tests add products to the same database, so every test here puts a random word
// in its product titles and searches for it with q, then it only sees its own products
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ProductSearchIT {

    @Autowired
    private TestRestTemplate restTemplate;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void searchFindsTitleAndDescriptionIgnoringCase() {
        String word = uniqueWord();
        String admin = admin();
        createProduct(admin, word + " Phone", "plain", 100, 1, "Search Cat");
        createProduct(admin, "Charger", "works with " + word.toUpperCase() + " phones", 20, 1, "Search Cat");
        createProduct(admin, "Unrelated", "nothing here", 20, 1, "Search Cat");

        Map<String, Object> page = search("q=" + word.toLowerCase());
        assertEquals(2, ((Number) page.get("totalItems")).intValue());
    }

    @Test
    void percentAndUnderscoreAreSearchedAsPlainText() {
        String word = uniqueWord();
        String admin = admin();
        createProduct(admin, word + " 50% off", "sale", 10, 1, "Search Cat");
        createProduct(admin, word + " 500 off", "no sale", 10, 1, "Search Cat");

        // without escaping, % would match anything and both products would come back
        assertEquals(List.of(word + " 50% off"), titles(searchText(word + " 50%")));
        assertEquals(0, ((Number) searchText(word + " 50_").get("totalItems")).intValue());
    }

    @Test
    void filtersByCategoryPriceAndStock() {
        String word = uniqueWord();
        String admin = admin();
        // A creates the category, B and C reuse it by id, D gets a category of its own
        UUID category = createProduct(admin, word + " A", "x", 50, 5, "Cat " + word).getCategory().getSysId();
        createProduct(admin, word + " B", "x", 150, 5, Map.of("sysId", category));
        createProduct(admin, word + " C", "x", 250, 0, Map.of("sysId", category));
        createProduct(admin, word + " D", "x", 150, 5, "Other " + word);

        assertEquals(List.of(word + " A", word + " B", word + " C"), titles(search("q=" + word + "&categoryId=" + category)));
        assertEquals(List.of(word + " B", word + " D"), titles(search("q=" + word + "&minPrice=100&maxPrice=200")));
        assertEquals(List.of(word + " A", word + " B", word + " D"), titles(search("q=" + word + "&inStock=true")));
        assertEquals(List.of(word + " B"), titles(search("q=" + word + "&categoryId=" + category + "&minPrice=100&inStock=true")));
    }

    @Test
    void pagesCoverEveryProductOnceEvenWithTiedPrices() {
        String word = uniqueWord();
        String admin = admin();
        for (int i = 0; i < 7; i++) {
            // all the same price, so only the id tiebreaker keeps the order stable
            createProduct(admin, word + " item", "x", 10, 1, "Search Cat");
        }

        Map<String, Object> first = search("q=" + word + "&size=3&sortBy=price");
        assertEquals(7, ((Number) first.get("totalItems")).intValue());
        assertEquals(3, ((Number) first.get("totalPages")).intValue());
        assertEquals(true, first.get("hasNext"));

        List<String> ids = new ArrayList<>();
        for (int p = 0; p < 3; p++) {
            ids.addAll(ids(search("q=" + word + "&size=3&sortBy=price&page=" + p)));
        }
        assertEquals(7, ids.size());
        assertEquals(7, new HashSet<>(ids).size());
        assertEquals(false, search("q=" + word + "&size=3&page=2").get("hasNext"));
    }

    @Test
    void sortsByPriceAndTitleBothWays() {
        String word = uniqueWord();
        String admin = admin();
        createProduct(admin, word + " b", "x", 30, 1, "Search Cat");
        createProduct(admin, word + " a", "x", 20, 1, "Search Cat");
        createProduct(admin, word + " c", "x", 10, 1, "Search Cat");

        assertEquals(List.of(word + " c", word + " a", word + " b"), titles(search("q=" + word + "&sortBy=price")));
        assertEquals(List.of(word + " b", word + " a", word + " c"), titles(search("q=" + word + "&sortBy=price&direction=DESC")));
        assertEquals(List.of(word + " a", word + " b", word + " c"), titles(search("q=" + word)));
        assertEquals(List.of(word + " c", word + " b", word + " a"), titles(search("q=" + word + "&sortBy=title&direction=desc")));
    }

    @Test
    void titleSortIgnoresCase() {
        String word = uniqueWord();
        String admin = admin();
        createProduct(admin, word + " Zebra", "x", 10, 1, "Search Cat");
        createProduct(admin, word + " apple", "x", 10, 1, "Search Cat");
        createProduct(admin, word + " Mango", "x", 10, 1, "Search Cat");

        assertEquals(List.of(word + " apple", word + " Mango", word + " Zebra"), titles(search("q=" + word)));
    }

    @Test
    void badQueriesAreRejected() {
        // only title and price can be sorted on, so nobody can order products by a hidden field
        ResponseEntity<Map> badSort = restTemplate.getForEntity("/products?sortBy=vendor.password", Map.class);
        assertEquals(HttpStatus.BAD_REQUEST, badSort.getStatusCode());
        assertTrue(((String) badSort.getBody().get("detail")).startsWith("sortBy can be one of"));

        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.getForEntity("/products?direction=up", String.class).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.getForEntity("/products?minPrice=50&maxPrice=10", String.class).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.getForEntity("/products?size=101", String.class).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.getForEntity("/products?size=0", String.class).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.getForEntity("/products?page=-1", String.class).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.getForEntity("/products?minPrice=-1", String.class).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, restTemplate.getForEntity("/products?categoryId=not-a-uuid", String.class).getStatusCode());
    }

    @Test
    void browsingNeedsNoLoginAndUsesDefaults() {
        ResponseEntity<Map> res = restTemplate.getForEntity("/products", Map.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertEquals(0, ((Number) res.getBody().get("page")).intValue());
        assertEquals(20, ((Number) res.getBody().get("size")).intValue());
    }

    // helpers

    private String uniqueWord() {
        return "srch" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private Map<String, Object> search(String query) {
        ResponseEntity<Map> res = restTemplate.getForEntity("/products?" + query, Map.class);
        assertEquals(HttpStatus.OK, res.getStatusCode(), String.valueOf(res.getBody()));
        return res.getBody();
    }

    // the {q} variable gets fully url-encoded, so % and spaces reach the server as typed
    private Map<String, Object> searchText(String text) {
        ResponseEntity<Map> res = restTemplate.getForEntity("/products?q={q}", Map.class, text);
        assertEquals(HttpStatus.OK, res.getStatusCode(), String.valueOf(res.getBody()));
        return res.getBody();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> items(Map<String, Object> page) {
        return (List<Map<String, Object>>) page.get("items");
    }

    private List<String> titles(Map<String, Object> page) {
        return items(page).stream().map(i -> (String) i.get("title")).toList();
    }

    private List<String> ids(Map<String, Object> page) {
        return items(page).stream().map(i -> (String) i.get("sysId")).toList();
    }

    private Product createProduct(String token, String title, String description, int price, int stock, String category) {
        return createProduct(token, title, description, price, stock, Map.of("title", category, "description", "for search test"));
    }

    private Product createProduct(String token, String title, String description, int price, int stock, Map<String, Object> category) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("description", description);
        body.put("price", price);
        body.put("stock", stock);
        body.put("category", category);
        ResponseEntity<Product> res = restTemplate.postForEntity("/products", new HttpEntity<>(body, bearer(token)), Product.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody();
    }

    private String admin() {
        ResponseEntity<LoginResponseDTO> res = restTemplate.postForEntity("/auth/login",
                Map.of("email", adminEmail, "password", adminPassword), LoginResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody().getAccessToken();
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
