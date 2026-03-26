package scaler.project.ecommercemasterbackendproject.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.UserAlreadyExistsException;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

// fake auth0 server, checks what we send and how we read auth0's answers
class Auth0ApiServiceTest {

    private static final String BASE = "https://test-tenant.auth0.com/";

    private MockRestServiceServer server;
    private Auth0ApiService service;
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        // the real decoder checks signature etc (spring code), here we only map claims
        decoder = token -> {
            if (!"good-id-token".equals(token)) {
                throw new JwtValidationException("bad token", List.of(new OAuth2Error("invalid_token")));
            }
            return Jwt.withTokenValue(token)
                    .header("alg", "RS256")
                    .subject("auth0|abc123")
                    .claim("email", "riya@test.com")
                    .claim("email_verified", true)
                    .claim("name", "Riya")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(60))
                    .build();
        };
        service = new Auth0ApiService(builder.build(), decoder, "client-1", "secret-1", "Username-Password-Authentication",
                "test-tenant.auth0.com");
    }

    @Test
    void loginSendsPasswordRealmGrantAndCustomerIp() throws Exception {
        server.expect(requestTo(BASE + "oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("auth0-forwarded-for", "203.0.113.7"))
                .andExpect(jsonPath("$.grant_type").value("http://auth0.com/oauth/grant-type/password-realm"))
                .andExpect(jsonPath("$.realm").value("Username-Password-Authentication"))
                .andExpect(jsonPath("$.username").value("riya@test.com"))
                .andExpect(jsonPath("$.client_secret").value("secret-1"))
                .andExpect(jsonPath("$.scope").value("openid profile email"))
                .andRespond(withSuccess("{\"access_token\":\"x\",\"id_token\":\"good-id-token\"}", MediaType.APPLICATION_JSON));

        Auth0UserDTO user = service.loginWithPassword("riya@test.com", "Customer@123", "203.0.113.7");
        assertEquals("auth0|abc123", user.getSubject());
        assertEquals("riya@test.com", user.getEmail());
        assertTrue(user.isEmailVerified());
        server.verify();
    }

    @Test
    void wrongPasswordIs401() {
        server.expect(requestTo(BASE + "oauth/token"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"invalid_grant\",\"error_description\":\"Wrong email or password.\"}"));

        Auth0LoginException e = assertThrows(Auth0LoginException.class,
                () -> service.loginWithPassword("riya@test.com", "bad", "1.1.1.1"));
        assertEquals(HttpStatus.UNAUTHORIZED, e.getStatus());
        assertEquals("invalid_credentials", e.getErrorCode());
    }

    @Test
    void blockedAccountIs429() {
        server.expect(requestTo(BASE + "oauth/token"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"too_many_attempts\"}"));

        Auth0LoginException e = assertThrows(Auth0LoginException.class,
                () -> service.loginWithPassword("riya@test.com", "bad", "1.1.1.1"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, e.getStatus());
    }

    @Test
    void auth0SetupProblemIs502() {
        server.expect(requestTo(BASE + "oauth/token"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"unauthorized_client\",\"error_description\":\"Grant type not allowed\"}"));

        Auth0LoginException e = assertThrows(Auth0LoginException.class,
                () -> service.loginWithPassword("riya@test.com", "Customer@123", "1.1.1.1"));
        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatus());
    }

    @Test
    void invalidIdTokenIsRejected() {
        server.expect(requestTo(BASE + "oauth/token"))
                .andRespond(withSuccess("{\"id_token\":\"forged\"}", MediaType.APPLICATION_JSON));

        assertThrows(Auth0LoginException.class,
                () -> service.loginWithPassword("riya@test.com", "Customer@123", "1.1.1.1"));
    }

    @Test
    void signUpSendsConnectionAndEmail() throws Exception {
        server.expect(requestTo(BASE + "dbconnections/signup"))
                .andExpect(jsonPath("$.connection").value("Username-Password-Authentication"))
                .andExpect(jsonPath("$.email").value("riya@test.com"))
                .andExpect(jsonPath("$.client_id").value("client-1"))
                .andRespond(withSuccess("{\"_id\":\"abc123\",\"email\":\"riya@test.com\"}", MediaType.APPLICATION_JSON));

        service.signUp("Riya", "riya@test.com", "Customer@123");
        server.verify();
    }

    @Test
    void signUpWithTakenEmailIs409() {
        server.expect(requestTo(BASE + "dbconnections/signup"))
                .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"invalid_signup\",\"description\":\"Invalid sign up\"}"));

        assertThrows(UserAlreadyExistsException.class, () -> service.signUp("Riya", "riya@test.com", "Customer@123"));
    }

    @Test
    void weakPasswordIs400WithAuth0Rules() {
        server.expect(requestTo(BASE + "dbconnections/signup"))
                .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"name\":\"PasswordStrengthError\",\"code\":\"invalid_password\","
                                + "\"policy\":\"* At least 8 characters in length\"}"));

        Auth0LoginException e = assertThrows(Auth0LoginException.class,
                () -> service.signUp("Riya", "riya@test.com", "weak"));
        assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
        assertTrue(e.getMessage().contains("At least 8 characters"), e.getMessage());
    }

    @Test
    void linkingGetsManagementTokenOnceAndSendsSecondaryIdToken() throws Exception {
        server.expect(requestTo(BASE + "oauth/token"))
                .andExpect(jsonPath("$.grant_type").value("client_credentials"))
                .andExpect(jsonPath("$.audience").value("https://test-tenant.auth0.com/api/v2/"))
                .andRespond(withSuccess("{\"access_token\":\"mgmt-token\",\"expires_in\":86400}", MediaType.APPLICATION_JSON));
        // "|" in the sub has to be encoded once in the path, not twice
        server.expect(requestTo(BASE + "api/v2/users/auth0%7Cabc/identities"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer mgmt-token"))
                .andExpect(jsonPath("$.link_with").value("secondary-id-token"))
                .andRespond(withSuccess("[{\"provider\":\"auth0\"},{\"provider\":\"google-oauth2\"}]", MediaType.APPLICATION_JSON));
        // second link reuses the token, so no second oauth/token call is expected
        server.expect(requestTo(BASE + "api/v2/users/auth0%7Cabc/identities"))
                .andExpect(header("Authorization", "Bearer mgmt-token"))
                .andRespond(withSuccess("[{\"provider\":\"auth0\"}]", MediaType.APPLICATION_JSON));

        assertEquals(List.of("auth0", "google-oauth2"), service.linkAccount("auth0|abc", "secondary-id-token"));
        service.linkAccount("auth0|abc", "secondary-id-token");
        server.verify();
    }

    @Test
    void managementApiNotAllowedIs502() {
        server.expect(requestTo(BASE + "oauth/token"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"access_denied\",\"error_description\":\"Client is not authorized to access the api\"}"));

        Auth0LoginException e = assertThrows(Auth0LoginException.class,
                () -> service.linkAccount("auth0|abc", "secondary-id-token"));
        assertEquals(HttpStatus.BAD_GATEWAY, e.getStatus());
    }
}
