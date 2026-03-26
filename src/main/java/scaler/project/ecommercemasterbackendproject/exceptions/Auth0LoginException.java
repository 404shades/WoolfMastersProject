package scaler.project.ecommercemasterbackendproject.exceptions;

import org.springframework.http.HttpStatus;

// customer login through auth0 failed or was rejected by us.
// password login returns it as json with the status, google login ends with a browser
// redirect, so there only the short error code is sent to the frontend in the url
public class Auth0LoginException extends Exception {
    private final String errorCode;
    private final HttpStatus status;

    public Auth0LoginException(String errorCode, HttpStatus status, String message) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
