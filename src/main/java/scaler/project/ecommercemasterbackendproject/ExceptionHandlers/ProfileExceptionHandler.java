package scaler.project.ecommercemasterbackendproject.ExceptionHandlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import scaler.project.ecommercemasterbackendproject.exceptions.ProfileNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorNotApprovedException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorProfileAlreadyExistsException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@ControllerAdvice
public class ProfileExceptionHandler {

    @ExceptionHandler(ProfileNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleProfileNotFound(ProfileNotFoundException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        pd.setTitle("Profile Not Found");
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(pd);
    }

    @ExceptionHandler(VendorProfileAlreadyExistsException.class)
    public ResponseEntity<ProblemDetail> handleVendorProfileAlreadyExists(VendorProfileAlreadyExistsException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        pd.setTitle("Vendor Profile Already Exists");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(pd);
    }

    @ExceptionHandler(VendorNotApprovedException.class)
    public ResponseEntity<ProblemDetail> handleVendorNotApproved(VendorNotApprovedException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        pd.setTitle("Vendor Not Approved");
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(pd);
    }
}
