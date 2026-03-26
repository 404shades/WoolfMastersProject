package scaler.project.ecommercemasterbackendproject.controllers;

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
import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.models.RoleName;
import scaler.project.ecommercemasterbackendproject.services.AuthService;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// auth0 and google can't be called from a test, so we start right after spring has checked
// the id token: AuthService.loginWithSocial gets the same data the success handler gives it
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SocialLoginIT {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private AuthService authService;

    @Test
    void firstGoogleLoginCreatesCustomerAndCodeGivesTokens() throws Exception {
        Auth0UserDTO googleUser = googleUser("riya-" + UUID.randomUUID() + "@gmail.com");

        String code = authService.loginWithSocial(googleUser);
        LoginResponseDTO tokens = exchange(code);
        assertNotNull(tokens.getAccessToken());
        assertNotNull(tokens.getRefreshToken());

        UserResponseDTO me = me(tokens.getAccessToken());
        assertEquals(googleUser.getEmail(), me.getEmail());
        assertEquals(Set.of(RoleName.CUSTOMER), me.getRoles());
    }

    @Test
    void codeWorksOnlyOnce() throws Exception {
        String code = authService.loginWithSocial(googleUser("once-" + UUID.randomUUID() + "@gmail.com"));

        exchange(code);
        assertEquals(HttpStatus.UNAUTHORIZED, exchangeRaw(code).getStatusCode());
    }

    @Test
    void secondLoginFindsSameAccountBySub() throws Exception {
        Auth0UserDTO googleUser = googleUser("again-" + UUID.randomUUID() + "@gmail.com");

        UserResponseDTO first = me(exchange(authService.loginWithSocial(googleUser)).getAccessToken());
        UserResponseDTO second = me(exchange(authService.loginWithSocial(googleUser)).getAccessToken());
        assertEquals(first.getSysId(), second.getSysId());
    }

    @Test
    void emailOfLocalAccountIsNotJoined() {
        String email = "local-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup",
                Map.of("name", "Local User", "email", email, "password", "Customer@123"), String.class);

        Auth0LoginException e = assertThrows(Auth0LoginException.class,
                () -> authService.loginWithSocial(googleUser(email)));
        assertEquals("account_exists", e.getErrorCode());
    }

    @Test
    void unverifiedEmailIsRejected() {
        Auth0UserDTO googleUser = googleUser("unverified-" + UUID.randomUUID() + "@gmail.com");
        googleUser.setEmailVerified(false);

        Auth0LoginException e = assertThrows(Auth0LoginException.class,
                () -> authService.loginWithSocial(googleUser));
        assertEquals("email_not_verified", e.getErrorCode());
    }

    @Test
    void googleAccountCannotUsePasswordLogin() throws Exception {
        String email = "nopassword-" + UUID.randomUUID() + "@gmail.com";
        authService.loginWithSocial(googleUser(email));

        for (String password : new String[]{"", "anything"}) {
            ResponseEntity<String> res = restTemplate.postForEntity("/auth/login",
                    Map.of("email", email, "password", password), String.class);
            assertTrue(res.getStatusCode().is4xxClientError(), "password login must fail, got " + res.getStatusCode());
        }
    }

    private Auth0UserDTO googleUser(String email) {
        Auth0UserDTO user = new Auth0UserDTO();
        user.setSubject("google-oauth2|" + UUID.randomUUID());
        user.setEmail(email);
        user.setEmailVerified(true);
        user.setName("Google Customer");
        return user;
    }

    private LoginResponseDTO exchange(String code) {
        ResponseEntity<LoginResponseDTO> res = restTemplate.postForEntity("/auth/customer/token",
                Map.of("code", code), LoginResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        return res.getBody();
    }

    private ResponseEntity<String> exchangeRaw(String code) {
        return restTemplate.postForEntity("/auth/customer/token", Map.of("code", code), String.class);
    }

    private UserResponseDTO me(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        ResponseEntity<UserResponseDTO> res = restTemplate.exchange("/users/me", HttpMethod.GET,
                new HttpEntity<>(headers), UserResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody();
    }
}
