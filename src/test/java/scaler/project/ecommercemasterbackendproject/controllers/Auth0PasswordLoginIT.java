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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.UserResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.models.RoleName;
import scaler.project.ecommercemasterbackendproject.services.Auth0Service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// auth0 itself is mocked, the calls to it are tested in Auth0ApiServiceTest.
// here we test what our app does with auth0's answer
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class Auth0PasswordLoginIT {

    private static final String PASSWORD = "Customer@123";

    @Autowired
    private TestRestTemplate restTemplate;

    @MockitoBean
    private Auth0Service auth0Service;

    @Test
    void signUpCreatesAccountAtAuth0Only() throws Exception {
        String email = "signup-" + UUID.randomUUID() + "@test.com";

        ResponseEntity<String> res = signUp(email);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        verify(auth0Service).signUp("Email Customer", email, PASSWORD);

        // no local user until the first login with a verified email
        when(auth0Service.loginWithPassword(eq(email), eq(PASSWORD), anyString())).thenReturn(auth0User(email, false));
        assertEquals(HttpStatus.FORBIDDEN, loginRaw(email).getStatusCode());
    }

    @Test
    void signUpWithEmailOfLocalAccountIsRejectedBeforeAuth0() throws Exception {
        String email = "local-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup",
                Map.of("name", "Local User", "email", email, "password", PASSWORD), String.class);

        assertEquals(HttpStatus.CONFLICT, signUp(email).getStatusCode());
        verify(auth0Service, never()).signUp(anyString(), eq(email), anyString());
    }

    @Test
    void firstVerifiedLoginCreatesCustomerAndSecondFindsIt() throws Exception {
        String email = "login-" + UUID.randomUUID() + "@test.com";
        Auth0UserDTO auth0User = auth0User(email, true);
        when(auth0Service.loginWithPassword(eq(email), eq(PASSWORD), anyString())).thenReturn(auth0User);

        UserResponseDTO first = me(login(email).getAccessToken());
        assertEquals(email, first.getEmail());
        assertEquals(Set.of(RoleName.CUSTOMER), first.getRoles());

        UserResponseDTO second = me(login(email).getAccessToken());
        assertEquals(first.getSysId(), second.getSysId());
    }

    @Test
    void auth0ErrorsKeepTheirStatus() throws Exception {
        String email = "wrong-" + UUID.randomUUID() + "@test.com";
        when(auth0Service.loginWithPassword(eq(email), any(), anyString())).thenThrow(
                new Auth0LoginException("invalid_credentials", HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        ResponseEntity<Map> res = restTemplate.postForEntity("/auth/customer/login",
                Map.of("email", email, "password", "Wrong@123"), Map.class);
        assertEquals(HttpStatus.UNAUTHORIZED, res.getStatusCode());
        assertEquals("invalid_credentials", res.getBody().get("errorCode"));
    }

    @Test
    void auth0EmailAccountCannotUseLocalPasswordLogin() throws Exception {
        String email = "nolocal-" + UUID.randomUUID() + "@test.com";
        when(auth0Service.loginWithPassword(eq(email), eq(PASSWORD), anyString())).thenReturn(auth0User(email, true));
        login(email);

        ResponseEntity<String> res = restTemplate.postForEntity("/auth/login",
                Map.of("email", email, "password", PASSWORD), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, res.getStatusCode());
    }

    private Auth0UserDTO auth0User(String email, boolean verified) {
        Auth0UserDTO user = new Auth0UserDTO();
        user.setSubject("auth0|" + UUID.randomUUID());
        user.setEmail(email);
        user.setEmailVerified(verified);
        user.setName("Email Customer");
        return user;
    }

    private ResponseEntity<String> signUp(String email) {
        return restTemplate.postForEntity("/auth/customer/signup",
                Map.of("name", "Email Customer", "email", email, "password", PASSWORD), String.class);
    }

    private ResponseEntity<String> loginRaw(String email) {
        return restTemplate.postForEntity("/auth/customer/login",
                Map.of("email", email, "password", PASSWORD), String.class);
    }

    private LoginResponseDTO login(String email) {
        ResponseEntity<LoginResponseDTO> res = restTemplate.postForEntity("/auth/customer/login",
                Map.of("email", email, "password", PASSWORD), LoginResponseDTO.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        return res.getBody();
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
