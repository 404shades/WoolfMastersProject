package scaler.project.ecommercemasterbackendproject.configs;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;

import java.util.Map;

// spring's default resolver already adds state and nonce. on top of that we add
// - pkce, spring only adds it for public clients by default but it is good for us too
// - auth0's "connection" param, so the customer goes straight to google
// it also keeps the link ticket in the session when google login was started for account linking
public class Auth0AuthorizationRequestResolver implements OAuth2AuthorizationRequestResolver {

    static final String LINK_TICKET_SESSION_KEY = "auth0.linkTicket";

    private final DefaultOAuth2AuthorizationRequestResolver defaultResolver;
    private final Map<String, String> connections;

    public Auth0AuthorizationRequestResolver(ClientRegistrationRepository clientRegistrationRepository,
                                             String authorizationBaseUri,
                                             Map<String, String> connections) {
        this.defaultResolver = new DefaultOAuth2AuthorizationRequestResolver(clientRegistrationRepository, authorizationBaseUri);
        this.defaultResolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        this.connections = connections;
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return rememberLinkTicket(request, addConnection(defaultResolver.resolve(request)));
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String clientRegistrationId) {
        return rememberLinkTicket(request, addConnection(defaultResolver.resolve(request, clientRegistrationId)));
    }

    // the ticket is only checked at the end (SelfAccountLinkingService), here we just carry it.
    // a normal login clears an old ticket, so a cancelled linking can't turn a later login into a link
    private OAuth2AuthorizationRequest rememberLinkTicket(HttpServletRequest request, OAuth2AuthorizationRequest authorizationRequest) {
        if (authorizationRequest == null) {
            return null;
        }
        String ticket = request.getParameter(Auth0ClientConfig.LINK_TICKET_PARAM);
        HttpSession session = request.getSession();
        if (ticket == null || ticket.isBlank()) {
            session.removeAttribute(LINK_TICKET_SESSION_KEY);
            return authorizationRequest;
        }
        session.setAttribute(LINK_TICKET_SESSION_KEY, ticket);
        // auth0 remembers the last login in its own cookie and would quietly give back that
        // same account. for linking the customer has to be able to log in with a different one
        return OAuth2AuthorizationRequest.from(authorizationRequest)
                .additionalParameters(params -> params.put("prompt", "login"))
                .build();
    }

    private OAuth2AuthorizationRequest addConnection(OAuth2AuthorizationRequest authorizationRequest) {
        if (authorizationRequest == null) {
            return null;
        }
        String registrationId = authorizationRequest.getAttribute(OAuth2ParameterNames.REGISTRATION_ID);
        String connection = connections.get(registrationId);
        if (connection == null) {
            // without a connection auth0 shows its own page, which we don't want
            throw new IllegalStateException("No auth0 connection configured for " + registrationId);
        }
        return OAuth2AuthorizationRequest.from(authorizationRequest)
                .additionalParameters(params -> params.put("connection", connection))
                .build();
    }
}
