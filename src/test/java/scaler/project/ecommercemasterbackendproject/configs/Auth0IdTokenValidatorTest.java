package scaler.project.ecommercemasterbackendproject.configs;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class Auth0IdTokenValidatorTest {

    private static final String ISSUER = Auth0ClientConfig.issuer("test-tenant.auth0.com");
    private final OAuth2TokenValidator<Jwt> validator = Auth0ClientConfig.idTokenValidator(ISSUER, "our-client");

    @Test
    void tokenForOurAppIsAccepted() {
        assertFalse(validator.validate(token(ISSUER, "our-client", 300)).hasErrors());
    }

    @Test
    void tokenForAnotherAppIsRejected() {
        assertTrue(validator.validate(token(ISSUER, "other-client", 300)).hasErrors());
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() {
        assertTrue(validator.validate(token("https://evil.example.com/", "our-client", 300)).hasErrors());
    }

    @Test
    void expiredTokenIsRejected() {
        // spring allows 60 seconds of clock difference, so go well past that
        assertTrue(validator.validate(token(ISSUER, "our-client", -600)).hasErrors());
    }

    private Jwt token(String issuer, String audience, long expiresInSeconds) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .issuer(issuer)
                .audience(List.of(audience))
                .subject("auth0|abc")
                .issuedAt(now.minusSeconds(Math.abs(expiresInSeconds) + 10))
                .expiresAt(now.plusSeconds(expiresInSeconds))
                .build();
    }
}
