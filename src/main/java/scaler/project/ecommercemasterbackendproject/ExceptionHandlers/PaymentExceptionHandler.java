package scaler.project.ecommercemasterbackendproject.ExceptionHandlers;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import scaler.project.ecommercemasterbackendproject.exceptions.PaymentNotFoundException;
import scaler.project.ecommercemasterbackendproject.payments.InvalidPaymentRequestException;
import scaler.project.ecommercemasterbackendproject.payments.InvalidWebhookException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;

@Order(Ordered.HIGHEST_PRECEDENCE)
@ControllerAdvice
public class PaymentExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(PaymentExceptionHandler.class);

    @ExceptionHandler(PaymentNotFoundException.class)
    public ResponseEntity<ProblemDetail> handlePaymentNotFound(PaymentNotFoundException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        pd.setTitle("Payment Not Found");
        pd.setProperty("paymentId", e.getPaymentId());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(pd);
    }

    @ExceptionHandler(InvalidPaymentRequestException.class)
    public ResponseEntity<ProblemDetail> handleInvalidPaymentRequest(InvalidPaymentRequestException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        pd.setTitle("Payment Not Possible");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(pd);
    }

    // no details back, whoever sent a bad webhook doesn't need to know why it failed for security prupise
    @ExceptionHandler(InvalidWebhookException.class)
    public ResponseEntity<ProblemDetail> handleInvalidWebhook(InvalidWebhookException e) {
        log.warn("Rejected payment webhook: {}", e.getMessage());
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Invalid webhook");
        pd.setTitle("Invalid Webhook");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(pd);
    }

    // the provider's error can contain internal details, so it is only logged
    @ExceptionHandler(PaymentGatewayException.class)
    public ResponseEntity<ProblemDetail> handleGateway(PaymentGatewayException e) {
        log.warn("Payment provider error: {}", e.getMessage(), e);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "Payment service is not available right now, please try again");
        pd.setTitle("Payment Provider Error");
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(pd);
    }
}
