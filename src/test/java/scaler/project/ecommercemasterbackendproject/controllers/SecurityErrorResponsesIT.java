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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

// 401 and 403 come from the security rules, before any controller. They must still look like
// every other error of the API (and like the API docs say): a ProblemDetail
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SecurityErrorResponsesIT {

    @Autowired
    private TestRestTemplate restTemplate;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Test
    void noTokenIsA401ProblemDetail() {
        ResponseEntity<Map> res = restTemplate.getForEntity("/users/me", Map.class);
        assertProblem(res, HttpStatus.UNAUTHORIZED, "/users/me");
    }

    @Test
    void badTokenIsA401ProblemDetail() {
        ResponseEntity<Map> res = restTemplate.exchange("/orders", HttpMethod.GET, new HttpEntity<>(bearer("not.a.real.token")), Map.class);
        assertProblem(res, HttpStatus.UNAUTHORIZED, "/orders");
    }

    @Test
    void wrongRoleIsA403ProblemDetail() {
        // admin doesn't shop, the cart is for customers
        ResponseEntity<Map> res = restTemplate.exchange("/cart", HttpMethod.GET, new HttpEntity<>(bearer(admin())), Map.class);
        assertProblem(res, HttpStatus.FORBIDDEN, "/cart");
        assertEquals("Your role can't use this endpoint", res.getBody().get("detail"));
    }

    private void assertProblem(ResponseEntity<Map> res, HttpStatus status, String path) {
        assertEquals(status, res.getStatusCode());
        assertTrue(MediaType.APPLICATION_PROBLEM_JSON.isCompatibleWith(res.getHeaders().getContentType()), String.valueOf(res.getHeaders().getContentType()));
        assertEquals(status.value(), res.getBody().get("status"));
        assertNotNull(res.getBody().get("title"));
        assertNotNull(res.getBody().get("detail"));
        assertEquals(path, res.getBody().get("instance"));
    }

    private String admin() {
        ResponseEntity<LoginResponseDTO> res = restTemplate.postForEntity("/auth/login",
                Map.of("email", adminEmail, "password", adminPassword), LoginResponseDTO.class);
        return res.getBody().getAccessToken();
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
