package scaler.project.ecommercemasterbackendproject.exceptions;

public class VendorNotApprovedException extends Exception {

    public VendorNotApprovedException() {
        super("Your vendor profile has to be approved before you can sell products");
    }
}
