package scaler.project.ecommercemasterbackendproject.configs;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

// customer cancelled at google, state didn't match, id token was invalid etc.
// the details are only logged, the frontend just gets a generic error code
@Component
public class SocialLoginFailureHandler implements AuthenticationFailureHandler {
    private static final Logger log = LoggerFactory.getLogger(SocialLoginFailureHandler.class);

    String redirectUrl;

    public SocialLoginFailureHandler(@Value("${social-login.redirect-url}") String redirectUrl) {
        this.redirectUrl = redirectUrl;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        log.info("Social login failed: {}", exception.getMessage());
        response.sendRedirect(UriComponentsBuilder.fromUriString(redirectUrl)
                .queryParam("error", "login_failed").build().toUriString());
    }
}
