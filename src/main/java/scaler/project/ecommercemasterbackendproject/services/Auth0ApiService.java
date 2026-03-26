package scaler.project.ecommercemasterbackendproject.services;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.UserAlreadyExistsException;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class Auth0ApiService implements Auth0Service {
    private static final Logger log = LoggerFactory.getLogger(Auth0ApiService.class);

    // auth0's version of the password grant where we also say which connection to check
    private static final String PASSWORD_REALM_GRANT = "http://auth0.com/oauth/grant-type/password-realm";

    RestClient auth0RestClient;
    JwtDecoder idTokenDecoder;
    String clientId;
    String clientSecret;
    String connection;
    String managementAudience;

    // management api token, reused until shortly before it expires
    private String managementToken;
    private Instant managementTokenExpiresAt = Instant.EPOCH;

    public Auth0ApiService(RestClient auth0RestClient,
                           JwtDecoder idTokenDecoder,
                           @Value("${auth0.client-id}") String clientId,
                           @Value("${auth0.client-secret}") String clientSecret,
                           @Value("${auth0.database-connection}") String connection,
                           @Value("${auth0.domain}") String domain) {
        this.auth0RestClient = auth0RestClient;
        this.idTokenDecoder = idTokenDecoder;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.connection = connection;
        // auth0 only gives a management token for exactly this audience
        this.managementAudience = "https://" + domain + "/api/v2/";
    }

    // auth0 keeps the password and sends the verification email itself
    @Override
    public void signUp(String name, String email, String password) throws UserAlreadyExistsException, Auth0LoginException {
        Map<String, String> body = Map.of(
                "client_id", clientId,
                "connection", connection,
                "email", email,
                "password", password,
                "name", name);
        try {
            auth0RestClient.post()
                    .uri("dbconnections/signup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            Map<String, Object> error = errorBody(e);
            String code = String.valueOf(error.get("code"));
            // auth0 answers "invalid_signup" when the email is taken (or "user_exists" on some tenants)
            if ("invalid_signup".equals(code) || "user_exists".equals(code)) {
                throw new UserAlreadyExistsException(email);
            }
            if ("invalid_password".equals(code) || String.valueOf(error.get("name")).startsWith("Password")) {
                throw new Auth0LoginException("weak_password", HttpStatus.BAD_REQUEST, passwordRuleMessage(error));
            }
            log.warn("Auth0 signup failed with {}: {}", e.getStatusCode(), error);
            throw unavailable();
        } catch (RestClientException e) {
            log.warn("Could not reach auth0 for signup", e);
            throw unavailable();
        }
    }

    @Override
    public Auth0UserDTO loginWithPassword(String email, String password, String clientIp) throws Auth0LoginException {
        Map<String, String> body = new HashMap<>();
        body.put("grant_type", PASSWORD_REALM_GRANT);
        body.put("realm", connection);
        body.put("username", email);
        body.put("password", password);
        body.put("client_id", clientId);
        body.put("client_secret", clientSecret);
        // openid gives us the id token, profile and email put name and email in it
        body.put("scope", "openid profile email");

        TokenResponse tokenResponse;
        try {
            tokenResponse = auth0RestClient.post()
                    .uri("oauth/token")
                    .contentType(MediaType.APPLICATION_JSON)
                    // every login reaches auth0 from our server ip. without the customer's ip,
                    // auth0's brute force protection would block our server for all customers
                    .header("auth0-forwarded-for", clientIp)
                    .body(body)
                    .retrieve()
                    .body(TokenResponse.class);
        } catch (RestClientResponseException e) {
            throw loginError(e);
        } catch (RestClientException e) {
            log.warn("Could not reach auth0 for login", e);
            throw unavailable();
        }

        if (tokenResponse == null || tokenResponse.idToken() == null) {
            log.warn("Auth0 login response had no id token, is the openid scope allowed?");
            throw unavailable();
        }
        return toAuth0User(tokenResponse.idToken());
    }

    // links the secondary account into the primary one. auth0 checks the id token again,
    // it has to be for our client. after this both logins give the primary account's sub
    @Override
    public List<String> linkAccount(String primarySub, String secondaryIdToken) throws Auth0LoginException {
        try {
            List<Map<String, Object>> identities = auth0RestClient.post()
                    // as a template variable so the "|" in the sub (auth0|123) gets encoded once
                    .uri("api/v2/users/{userId}/identities", primarySub)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("link_with", secondaryIdToken))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return identities == null ? List.of() : identities.stream()
                    .map(identity -> String.valueOf(identity.get("provider")))
                    .toList();
        } catch (RestClientResponseException e) {
            log.warn("Auth0 account linking failed with {}: {}", e.getStatusCode(), errorBody(e));
            throw new Auth0LoginException("link_failed", HttpStatus.BAD_GATEWAY,
                    "Could not link the accounts right now, please try again later");
        } catch (RestClientException e) {
            log.warn("Could not reach auth0 for account linking", e);
            throw unavailable();
        }
    }

    // client credentials token for auth0's management api. our app needs to be allowed
    // to call it in the dashboard (APIs -> Auth0 Management API), with the update:users scope
    private synchronized String managementToken() throws Auth0LoginException {
        if (managementToken != null && Instant.now().isBefore(managementTokenExpiresAt)) {
            return managementToken;
        }
        Map<String, String> body = Map.of(
                "grant_type", "client_credentials",
                "client_id", clientId,
                "client_secret", clientSecret,
                "audience", managementAudience);
        try {
            ManagementTokenResponse response = auth0RestClient.post()
                    .uri("oauth/token")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(ManagementTokenResponse.class);
            if (response == null || response.accessToken() == null) {
                throw unavailable();
            }
            managementToken = response.accessToken();
            // one minute early, so a token never runs out in the middle of a call
            managementTokenExpiresAt = Instant.now().plusSeconds(Math.max(0, response.expiresIn() - 60));
            return managementToken;
        } catch (RestClientResponseException e) {
            // access_denied here usually means the app is not allowed to use the management api
            log.warn("Auth0 management token request failed with {}: {}", e.getStatusCode(), errorBody(e));
            throw unavailable();
        } catch (RestClientException e) {
            log.warn("Could not reach auth0 for a management token", e);
            throw unavailable();
        }
    }

    private Auth0UserDTO toAuth0User(String idToken) throws Auth0LoginException {
        Jwt jwt;
        try {
            jwt = idTokenDecoder.decode(idToken);
        } catch (JwtException e) {
            log.warn("Auth0 id token rejected: {}", e.getMessage());
            throw unavailable();
        }
        Auth0UserDTO user = new Auth0UserDTO();
        user.setSubject(jwt.getSubject());
        user.setEmail(jwt.getClaimAsString("email"));
        user.setEmailVerified(Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")));
        user.setName(jwt.getClaimAsString("name"));
        user.setIdToken(idToken);
        return user;
    }

    private Auth0LoginException loginError(RestClientResponseException e) {
        Map<String, Object> error = errorBody(e);
        String code = String.valueOf(error.get("error"));
        return switch (code) {
            // same message for wrong email and wrong password, like /auth/login
            case "invalid_grant" -> new Auth0LoginException("invalid_credentials", HttpStatus.UNAUTHORIZED,
                    "Invalid email or password");
            case "too_many_attempts" -> new Auth0LoginException("too_many_attempts", HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed logins, this account is blocked for a while. check your email to unblock it");
            case "mfa_required" -> new Auth0LoginException("mfa_required", HttpStatus.FORBIDDEN,
                    "Multi factor login is not supported yet");
            default -> {
                // unauthorized_client etc: something is wrong in the auth0 setup, not the customer's fault
                log.warn("Auth0 login failed with {}: {}", e.getStatusCode(), error);
                yield unavailable();
            }
        };
    }

    private Auth0LoginException unavailable() {
        return new Auth0LoginException("login_unavailable", HttpStatus.BAD_GATEWAY,
                "Login is not available right now, please try again later");
    }

    // auth0 sends the rules as "policy" text, and sometimes only a description
    private String passwordRuleMessage(Map<String, Object> error) {
        Object policy = error.get("policy");
        if (policy instanceof String text && !text.isBlank()) {
            return "Password is too weak. " + text.trim();
        }
        return "Password is too weak, use at least 8 characters with lower case, upper case and a number";
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> errorBody(RestClientResponseException e) {
        try {
            Map<String, Object> body = e.getResponseBodyAs(Map.class);
            return body == null ? Map.of() : body;
        } catch (RuntimeException parseError) {
            return Map.of("raw", e.getResponseBodyAsString());
        }
    }

    record TokenResponse(@JsonProperty("id_token") String idToken) {
    }

    record ManagementTokenResponse(@JsonProperty("access_token") String accessToken,
                                   @JsonProperty("expires_in") long expiresIn) {
    }
}
