package scaler.project.ecommercemasterbackendproject.exceptions;

public class VendorProfileAlreadyExistsException extends Exception {

    public VendorProfileAlreadyExistsException(String email) {
        super("Vendor profile already exists for " + email);
    }
}
