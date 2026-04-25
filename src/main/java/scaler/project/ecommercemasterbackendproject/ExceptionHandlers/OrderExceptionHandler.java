package scaler.project.ecommercemasterbackendproject.ExceptionHandlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import scaler.project.ecommercemasterbackendproject.exceptions.CheckoutException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderItemNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderNotFoundException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@ControllerAdvice
public class OrderExceptionHandler {

    @ExceptionHandler(CheckoutException.class)
    public ResponseEntity<ProblemDetail> handleCheckout(CheckoutException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        pd.setTitle("Checkout Failed");
        pd.setProperty("errorCode", e.getErrorCode());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(pd);
    }

    @ExceptionHandler(OrderNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleOrderNotFound(OrderNotFoundException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        pd.setTitle("Order Not Found");
        pd.setProperty("orderId", e.getOrderId());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(pd);
    }

    @ExceptionHandler(OrderItemNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleOrderItemNotFound(OrderItemNotFoundException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        pd.setTitle("Order Item Not Found");
        pd.setProperty("itemId", e.getItemId());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(pd);
    }

    @ExceptionHandler(InvalidOrderStateException.class)
    public ResponseEntity<ProblemDetail> handleInvalidOrderState(InvalidOrderStateException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        pd.setTitle("Invalid Order State");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(pd);
    }
}
