package scaler.project.ecommercemasterbackendproject.configs;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

// auth0 is the oauth2/oidc provider for customer login (google and email/password).
// the registration is built here and not in application.properties, because with
// spring.security.oauth2.client.provider.*.issuer-uri spring calls auth0 on startup,
// and the app (and tests) would not start without internet or real auth0 values
@Configuration
public class Auth0ClientConfig {

    public static final String AUTHORIZATION_BASE_URI = "/auth/customer/oauth2/authorization";
    public static final String CALLBACK_BASE_URI = "/auth/customer/oauth2/callback";
    // sent along when google login is started to link google to an account (see UserController)
    public static final String LINK_TICKET_PARAM = "link_ticket";

    // our registration id -> auth0 connection. the connection is sent to auth0 so it
    // goes straight to google and never shows its own login page.
    // apple, facebook etc can be added later with one more entry here
    public static final Map<String, String> SOCIAL_CONNECTIONS = Map.of("google", "google-oauth2");

    @Bean
    public ClientRegistrationRepository clientRegistrationRepository(@Value("${auth0.domain}") String domain,
                                                                     @Value("${auth0.client-id}") String clientId,
                                                                     @Value("${auth0.client-secret}") String clientSecret) {
        String issuer = issuer(domain);

        ClientRegistration google = ClientRegistration.withRegistrationId("google")
                .clientName("Google")
                .clientId(clientId)
                .clientSecret(clientSecret)
                // auth0's default for a regular web app is "Client Secret (Post)", spring's default is basic
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}" + CALLBACK_BASE_URI + "/{registrationId}")
                .scope("openid", "profile", "email")
                .issuerUri(issuer)
                .authorizationUri(issuer + "authorize")
                .tokenUri(issuer + "oauth/token")
                .jwkSetUri(issuer + ".well-known/jwks.json")
                // no userinfo uri: name, email and email_verified already come in the id token
                .userNameAttributeName(IdTokenClaimNames.SUB)
                .build();

        return new InMemoryClientRegistrationRepository(google);
    }

    // used for the email/password login, where we call auth0 ourselves (google login goes through spring)
    @Bean
    public RestClient auth0RestClient(RestClient.Builder builder, @Value("${auth0.domain}") String domain) {
        // without timeouts a slow auth0 would keep our request threads waiting
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        return builder.baseUrl(issuer(domain)).requestFactory(requestFactory).build();
    }

    // checks the id token auth0 gives back on email/password login. auth0's public keys are
    // downloaded on the first login and not on startup, so the app starts without internet
    @Bean
    public JwtDecoder auth0IdTokenDecoder(@Value("${auth0.domain}") String domain,
                                          @Value("${auth0.client-id}") String clientId) {
        String issuer = issuer(domain);
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(issuer + ".well-known/jwks.json").build();
        decoder.setJwtValidator(idTokenValidator(issuer, clientId));
        return decoder;
    }

    // expiry + issuer, and the token has to be made for our app. without the audience check
    // an id token that auth0 gave to some other app of the same tenant would be accepted here
    static OAuth2TokenValidator<Jwt> idTokenValidator(String issuer, String clientId) {
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null && aud.contains(clientId)));
    }

    // auth0 puts the trailing slash in the "iss" claim, so it has to be here as well
    static String issuer(String domain) {
        return "https://" + domain + "/";
    }
}
