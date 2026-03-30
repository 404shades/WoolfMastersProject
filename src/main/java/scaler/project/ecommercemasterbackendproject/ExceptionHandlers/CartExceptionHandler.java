package scaler.project.ecommercemasterbackendproject.ExceptionHandlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import scaler.project.ecommercemasterbackendproject.exceptions.CartItemNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidCartItemException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@ControllerAdvice
public class CartExceptionHandler {

    @ExceptionHandler(CartItemNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleCartItemNotFound(CartItemNotFoundException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        pd.setTitle("Cart Item Not Found");
        pd.setProperty("productId", e.getProductId());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(pd);
    }

    @ExceptionHandler(InvalidCartItemException.class)
    public ResponseEntity<ProblemDetail> handleInvalidCartItem(InvalidCartItemException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        pd.setTitle("Invalid Cart Item");
        pd.setProperty("productId", e.getProductId());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(pd);
    }
}
