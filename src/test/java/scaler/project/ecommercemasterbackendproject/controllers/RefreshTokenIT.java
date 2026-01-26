package scaler.project.ecommercemasterbackendproject.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RefreshTokenIT {

    private static final String PASSWORD = "Customer@123";

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void refreshGivesNewPairAndOldTokenStopsWorking() {
        LoginResponseDTO login = signUpAndLogin();

        LoginResponseDTO refreshed = refresh(login.getRefreshToken());
        assertNotNull(refreshed.getAccessToken());
        assertNotEquals(login.getRefreshToken(), refreshed.getRefreshToken());

        assertEquals(HttpStatus.UNAUTHORIZED, refreshRaw(login.getRefreshToken()).getStatusCode());
    }

    @Test
    void reusingOldTokenRevokesEveryTokenOfTheUser() {
        LoginResponseDTO login = signUpAndLogin();
        LoginResponseDTO refreshed = refresh(login.getRefreshToken());

        // the old token comes again, it looks stolen
        assertEquals(HttpStatus.UNAUTHORIZED, refreshRaw(login.getRefreshToken()).getStatusCode());

        // so the newest one has to stop working as well
        assertEquals(HttpStatus.UNAUTHORIZED, refreshRaw(refreshed.getRefreshToken()).getStatusCode());
    }

    @Test
    void logoutRevokesRefreshToken() {
        LoginResponseDTO login = signUpAndLogin();

        ResponseEntity<Void> logout = restTemplate.postForEntity("/auth/logout",
                Map.of("refreshToken", login.getRefreshToken()), Void.class);
        assertEquals(HttpStatus.NO_CONTENT, logout.getStatusCode());

        assertEquals(HttpStatus.UNAUTHORIZED, refreshRaw(login.getRefreshToken()).getStatusCode());
    }

    private LoginResponseDTO signUpAndLogin() {
        String email = "refresh-" + UUID.randomUUID() + "@test.com";
        Map<String, String> signUp = Map.of("name", "Test Customer", "email", email, "password", PASSWORD);
        assertEquals(HttpStatus.CREATED, restTemplate.postForEntity("/auth/signup", signUp, String.class).getStatusCode());

        ResponseEntity<LoginResponseDTO> res = restTemplate.postForEntity("/auth/login",
                Map.of("email", email, "password", PASSWORD), LoginResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        return res.getBody();
    }

    private LoginResponseDTO refresh(String refreshToken) {
        ResponseEntity<LoginResponseDTO> res = restTemplate.postForEntity("/auth/refresh",
                Map.of("refreshToken", refreshToken), LoginResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        return res.getBody();
    }

    private ResponseEntity<String> refreshRaw(String refreshToken) {
        return restTemplate.postForEntity("/auth/refresh", Map.of("refreshToken", refreshToken), String.class);
    }
}
