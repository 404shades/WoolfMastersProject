package scaler.project.ecommercemasterbackendproject.configs;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;

// 401 and 403 decided by the security rules happen before any controller, so the
// @ExceptionHandler classes never see them. Without this the 401 had an empty body and the 403
// was Spring's default error json. Now they look like every other error of the API (ProblemDetail)
@Component
public class ProblemDetailSecurityErrors implements AuthenticationEntryPoint, AccessDeniedHandler {
    ObjectMapper objectMapper;

    public ProblemDetailSecurityErrors(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    // no token, or a token that is invalid or expired
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e) throws IOException {
        write(request, response, HttpStatus.UNAUTHORIZED, "Unauthorized", "Log in and send the access token as: Authorization: Bearer <token>");
    }

    // a valid token, but this role can't use the endpoint
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e) throws IOException {
        write(request, response, HttpStatus.FORBIDDEN, "Forbidden", "Your role can't use this endpoint");
    }

    private void write(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
                       String title, String detail) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
