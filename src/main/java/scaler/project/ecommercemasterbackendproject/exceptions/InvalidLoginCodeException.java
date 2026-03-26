package scaler.project.ecommercemasterbackendproject.exceptions;

public class InvalidLoginCodeException extends Exception {

    public InvalidLoginCodeException() {
        super("Login code is invalid, already used or has expired, please login again");
    }
}
