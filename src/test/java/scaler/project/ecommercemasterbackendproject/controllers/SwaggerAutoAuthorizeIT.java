package scaler.project.ecommercemasterbackendproject.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.*;

// Swagger UI logs itself in after a login call: its start script gets a response interceptor
// that puts the returned accessToken into Authorize (no copying tokens by hand)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SwaggerAutoAuthorizeIT {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void swaggerStartScriptAuthorizesWithTheLoginToken() {
        ResponseEntity<String> res = restTemplate.getForEntity("/swagger-ui/swagger-initializer.js", String.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        String script = res.getBody();

        assertTrue(script.contains("responseInterceptor"), script);
        assertTrue(script.contains("authActions.authorize"), script);
        assertTrue(script.contains("customer\\/login"), "covers the customer login too");
        // springdoc's own settings are still there
        assertTrue(script.contains("\"configUrl\" : \"/v3/api-docs/swagger-config\""), script);
        assertEquals(1, script.split("responseInterceptor", -1).length - 1, "added once");
    }

    @Test
    void swaggerKeepsTheTokenAcrossReloads() {
        String config = restTemplate.getForEntity("/v3/api-docs/swagger-config", String.class).getBody();
        assertTrue(config.contains("\"persistAuthorization\":true"), config);
    }
}
