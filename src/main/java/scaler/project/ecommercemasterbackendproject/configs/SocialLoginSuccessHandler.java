package scaler.project.ecommercemasterbackendproject.configs;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import scaler.project.ecommercemasterbackendproject.dtos.Auth0UserDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.Auth0LoginException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidLoginCodeException;
import scaler.project.ecommercemasterbackendproject.services.AccountLinkingService;
import scaler.project.ecommercemasterbackendproject.services.AuthService;

import java.io.IOException;

// runs after spring has swapped the code with auth0 and checked the id token
// (signature, issuer, audience, expiry and nonce). we only have to map it to our user
@Component
public class SocialLoginSuccessHandler implements AuthenticationSuccessHandler {
    private static final Logger log = LoggerFactory.getLogger(SocialLoginSuccessHandler.class);

    AuthService authService;
    AccountLinkingService accountLinkingService;
    String redirectUrl;

    public SocialLoginSuccessHandler(AuthService authService,
                                     AccountLinkingService accountLinkingService,
                                     @Value("${social-login.redirect-url}") String redirectUrl) {
        this.authService = authService;
        this.accountLinkingService = accountLinkingService;
        this.redirectUrl = redirectUrl;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        OidcUser oidcUser = (OidcUser) authentication.getPrincipal();

        Auth0UserDTO socialUser = new Auth0UserDTO();
        socialUser.setSubject(oidcUser.getSubject());
        socialUser.setEmail(oidcUser.getEmail());
        socialUser.setEmailVerified(Boolean.TRUE.equals(oidcUser.getEmailVerified()));
        socialUser.setName(oidcUser.getFullName());
        socialUser.setIdToken(oidcUser.getIdToken().getTokenValue());

        // the session was only needed to remember state/nonce/pkce between the two redirects,
        // and the link ticket when this google login was started to link accounts
        String linkTicket = null;
        HttpSession session = request.getSession(false);
        if (session != null) {
            linkTicket = (String) session.getAttribute(Auth0AuthorizationRequestResolver.LINK_TICKET_SESSION_KEY);
            session.invalidate();
        }

        String target = linkTicket == null ? login(socialUser) : link(linkTicket, socialUser);
        response.sendRedirect(target);
    }

    private String login(Auth0UserDTO socialUser) {
        try {
            String code = authService.loginWithSocial(socialUser);
            return frontendUrl("code", code);
        } catch (Auth0LoginException e) {
            log.info("Social login rejected for sub {}: {}", socialUser.getSubject(), e.getMessage());
            return frontendUrl("error", e.getErrorCode());
        } catch (RuntimeException e) {
            // example: two first logins of the same customer at once, the unique sub stops the second one
            log.warn("Social login failed for sub {}", socialUser.getSubject(), e);
            return frontendUrl("error", "login_failed");
        }
    }

    // no tokens here, the customer is already logged in on the frontend with the primary account
    private String link(String linkTicket, Auth0UserDTO socialUser) {
        try {
            accountLinkingService.linkGoogle(linkTicket, socialUser);
            return frontendUrl("linked", "google");
        } catch (InvalidLoginCodeException e) {
            log.info("Account linking with an invalid or expired ticket for sub {}", socialUser.getSubject());
            return frontendUrl("error", "link_expired");
        } catch (Auth0LoginException e) {
            log.info("Account linking rejected for sub {}: {}", socialUser.getSubject(), e.getMessage());
            return frontendUrl("error", e.getErrorCode());
        } catch (RuntimeException e) {
            log.warn("Account linking failed for sub {}", socialUser.getSubject(), e);
            return frontendUrl("error", "link_failed");
        }
    }

    private String frontendUrl(String param, String value) {
        return UriComponentsBuilder.fromUriString(redirectUrl).queryParam(param, value).build().toUriString();
    }
}
