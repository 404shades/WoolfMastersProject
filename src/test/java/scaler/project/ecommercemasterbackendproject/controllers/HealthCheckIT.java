package scaler.project.ecommercemasterbackendproject.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

// The container and the hosting platform call these without a token to decide if the app is alive
// and ready. Nothing else from actuator may be reachable from outside
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HealthCheckIT {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void healthLivenessAndReadinessAreUpWithoutLogin() {
        for (String path : new String[]{"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"}) {
            ResponseEntity<Map> res = restTemplate.getForEntity(path, Map.class);
            assertEquals(HttpStatus.OK, res.getStatusCode(), path);
            assertEquals("UP", res.getBody().get("status"), path);
        }
    }

    @Test
    void healthShowsNoDetails() {
        Map body = restTemplate.getForEntity("/actuator/health", Map.class).getBody();
        assertFalse(body.containsKey("components"), "database and disk details must stay hidden");
    }

    @Test
    void otherActuatorEndpointsAreNotPublished() {
        for (String path : new String[]{"/actuator/env", "/actuator/beans", "/actuator/configprops", "/actuator/heapdump"}) {
            HttpStatus status = HttpStatus.valueOf(restTemplate.getForEntity(path, String.class).getStatusCode().value());
            assertNotEquals(HttpStatus.OK, status, path);
        }
    }
}
