package scaler.project.ecommercemasterbackendproject.controllers;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.dtos.PaymentResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.PaymentNotFoundException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.services.PaymentService;

import java.util.List;
import java.util.UUID;

@RestController()
@RequestMapping("/orders/{orderId}/payments")
public class PaymentController {
    PaymentService paymentService;

    PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    // no body: the amount and currency come from the order, the provider from the config
    @PostMapping
    public ResponseEntity<PaymentResponseDTO> startPayment(@PathVariable UUID orderId,
                                                           @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException, InvalidOrderStateException, PaymentGatewayException {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentService.startPayment(userDetails.getUsername(), orderId));
    }

    @GetMapping
    public List<PaymentResponseDTO> getPayments(@PathVariable UUID orderId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException {
        return paymentService.getPayments(userDetails.getUsername(), orderId);
    }

    // the frontend calls this when the customer comes back from the provider's checkout
    @PostMapping("/{paymentId}/verify")
    public PaymentResponseDTO verifyPayment(@PathVariable UUID orderId, @PathVariable UUID paymentId,
                                            @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException, PaymentNotFoundException, PaymentGatewayException {
        return paymentService.verifyPayment(userDetails.getUsername(), orderId, paymentId);
    }
}
