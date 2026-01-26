package scaler.project.ecommercemasterbackendproject.exceptions;

public class InvalidRefreshTokenException extends Exception {

    public InvalidRefreshTokenException() {
        super("Refresh token is invalid or has expired, please login again");
    }
}
