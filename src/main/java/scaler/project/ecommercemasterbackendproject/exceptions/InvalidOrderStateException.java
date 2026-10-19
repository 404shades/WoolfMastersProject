package scaler.project.ecommercemasterbackendproject.exceptions;

// the order or item is not in a state that allows this (exmpl: cancel after shipping)
public class InvalidOrderStateException extends Exception {

    public InvalidOrderStateException(String message) {
        super(message);
    }
}
