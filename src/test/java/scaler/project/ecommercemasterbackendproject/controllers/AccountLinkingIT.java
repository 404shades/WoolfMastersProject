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
import org.springframework.web.util.UriComponentsBuilder;
import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.dtos.LoginResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidLoginCodeException;
import scaler.project.ecommercemasterbackendproject.services.AccountLinkingService;
import scaler.project.ecommercemasterbackendproject.services.AuthService;
import scaler.project.ecommercemasterbackendproject.services.Auth0Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// auth0 is mocked, this checks who is allowed to link what
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountLinkingIT {

    private static final String PASSWORD = "Long-Test-Password-123";

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private AuthService authService;

    @Autowired
    private AccountLinkingService accountLinkingService;

    @MockitoBean
    private Auth0Service auth0Service;

    @Test
    void emailAccountIsLinkedIntoLoggedInCustomer() throws Exception {
        Auth0UserDTO primary = auth0User("auth0|" + UUID.randomUUID(), "primary-" + UUID.randomUUID() + "@test.com", true);
        String token = loginAsAuth0Customer(primary);
        Auth0UserDTO secondary = auth0User("auth0|" + UUID.randomUUID(), "second-" + UUID.randomUUID() + "@test.com", true);
        when(auth0Service.loginWithPassword(eq(secondary.getEmail()), eq(PASSWORD), anyString())).thenReturn(secondary);
        when(auth0Service.linkAccount(primary.getSubject(), secondary.getIdToken())).thenReturn(List.of("auth0", "auth0"));

        ResponseEntity<Map> res = linkEmail(token, secondary.getEmail());
        assertEquals(HttpStatus.OK, res.getStatusCode());
        verify(auth0Service).linkAccount(primary.getSubject(), secondary.getIdToken());
    }

    @Test
    void localAccountCannotLink() throws Exception {
        String email = "local-" + UUID.randomUUID() + "@test.com";
        restTemplate.postForEntity("/auth/signup", Map.of("name", "Local", "email", email, "password", PASSWORD), String.class);
        String token = restTemplate.postForEntity("/auth/login", Map.of("email", email, "password", PASSWORD),
                LoginResponseDTO.class).getBody().getAccessToken();

        ResponseEntity<Map> res = linkEmail(token, "anything@test.com");
        assertEquals(HttpStatus.FORBIDDEN, res.getStatusCode());
        assertEquals("local_account", res.getBody().get("errorCode"));
        verify(auth0Service, never()).loginWithPassword(eq("anything@test.com"), anyString(), anyString());
    }

    @Test
    void loginThatAlreadyHasItsOwnAccountIsNotLinked() throws Exception {
        Auth0UserDTO primary = auth0User("auth0|" + UUID.randomUUID(), "p-" + UUID.randomUUID() + "@test.com", true);
        Auth0UserDTO other = auth0User("google-oauth2|" + UUID.randomUUID(), "o-" + UUID.randomUUID() + "@gmail.com", true);
        String token = loginAsAuth0Customer(primary);
        loginAsAuth0Customer(other);
        when(auth0Service.loginWithPassword(eq(other.getEmail()), eq(PASSWORD), anyString())).thenReturn(other);

        ResponseEntity<Map> res = linkEmail(token, other.getEmail());
        assertEquals(HttpStatus.CONFLICT, res.getStatusCode());
        assertEquals("account_in_use", res.getBody().get("errorCode"));
        verify(auth0Service, never()).linkAccount(anyString(), anyString());
    }

    @Test
    void alreadyLinkedAndUnverifiedAreRejected() throws Exception {
        Auth0UserDTO primary = auth0User("auth0|" + UUID.randomUUID(), "a-" + UUID.randomUUID() + "@test.com", true);
        String token = loginAsAuth0Customer(primary);

        // after linking auth0 returns the primary's sub for the other login too
        when(auth0Service.loginWithPassword(eq("same@test.com"), eq(PASSWORD), anyString())).thenReturn(primary);
        assertEquals("already_linked", linkEmail(token, "same@test.com").getBody().get("errorCode"));

        Auth0UserDTO unverified = auth0User("auth0|" + UUID.randomUUID(), "u-" + UUID.randomUUID() + "@test.com", false);
        when(auth0Service.loginWithPassword(eq(unverified.getEmail()), eq(PASSWORD), anyString())).thenReturn(unverified);
        ResponseEntity<Map> res = linkEmail(token, unverified.getEmail());
        assertEquals(HttpStatus.FORBIDDEN, res.getStatusCode());
        assertEquals("email_not_verified", res.getBody().get("errorCode"));
        verify(auth0Service, never()).linkAccount(anyString(), anyString());
    }

    @Test
    void googleLinkTicketWorksOnceAndOnlyForLinking() throws Exception {
        Auth0UserDTO primary = auth0User("auth0|" + UUID.randomUUID(), "g-" + UUID.randomUUID() + "@test.com", true);
        String token = loginAsAuth0Customer(primary);

        ResponseEntity<Map> start = restTemplate.exchange("/users/me/linked-accounts/google", HttpMethod.POST,
                new HttpEntity<>(bearer(token)), Map.class);
        assertEquals(HttpStatus.OK, start.getStatusCode());
        String linkUrl = (String) start.getBody().get("linkUrl");
        assertTrue(linkUrl.startsWith("/auth/customer/oauth2/authorization/google?link_ticket="), linkUrl);
        String ticket = UriComponentsBuilder.fromUriString(linkUrl).build().getQueryParams().getFirst("link_ticket");

        // a link ticket can't be swapped for login tokens
        assertEquals(HttpStatus.UNAUTHORIZED, restTemplate.postForEntity("/auth/customer/token",
                Map.of("code", ticket), String.class).getStatusCode());

        Auth0UserDTO google = auth0User("google-oauth2|" + UUID.randomUUID(), primary.getEmail(), true);
        when(auth0Service.linkAccount(primary.getSubject(), google.getIdToken())).thenReturn(List.of("auth0", "google-oauth2"));
        assertEquals(List.of("auth0", "google-oauth2"), accountLinkingService.linkGoogle(ticket, google).getProviders());

        assertThrows(InvalidLoginCodeException.class, () -> accountLinkingService.linkGoogle(ticket, google));
    }

    @Test
    void loginCodeCannotBeUsedAsLinkTicket() throws Exception {
        Auth0UserDTO victim = auth0User("auth0|" + UUID.randomUUID(), "v-" + UUID.randomUUID() + "@test.com", true);
        String loginCode = authService.loginWithSocial(victim);

        Auth0UserDTO attackersGoogle = auth0User("google-oauth2|" + UUID.randomUUID(), "x-" + UUID.randomUUID() + "@gmail.com", true);
        assertThrows(InvalidLoginCodeException.class, () -> accountLinkingService.linkGoogle(loginCode, attackersGoogle));
        verify(auth0Service, never()).linkAccount(anyString(), anyString());
    }

    @Test
    void adminWithoutCustomerRoleCannotReachLinking() {
        String token = restTemplate.postForEntity("/auth/login",
                Map.of("email", "admin@ecommerce.com", "password", "Admin@1234"), LoginResponseDTO.class).getBody().getAccessToken();
        assertEquals(HttpStatus.FORBIDDEN, linkEmail(token, "anything@test.com").getStatusCode());
    }

    private String loginAsAuth0Customer(Auth0UserDTO user) throws Exception {
        String code = authService.loginWithSocial(user);
        return authService.exchangeLoginCode(code).getAccessToken();
    }

    private ResponseEntity<Map> linkEmail(String token, String email) {
        return restTemplate.exchange("/users/me/linked-accounts/email", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", PASSWORD), bearer(token)), Map.class);
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private Auth0UserDTO auth0User(String sub, String email, boolean verified) {
        Auth0UserDTO user = new Auth0UserDTO();
        user.setSubject(sub);
        user.setEmail(email);
        user.setEmailVerified(verified);
        user.setName("Link Test");
        user.setIdToken("id-token-for-" + sub);
        return user;
    }
}
