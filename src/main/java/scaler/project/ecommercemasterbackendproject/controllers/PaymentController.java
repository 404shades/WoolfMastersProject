package scaler.project.ecommercemasterbackendproject.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import scaler.project.ecommercemasterbackendproject.configs.OpenApiConfig;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.models.PaymentStatus;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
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
@Tag(name = "Payments")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class PaymentController {
    PaymentService paymentService;

    PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    // no body: the amount and currency come from the order, the provider from the config
    @Operation(summary = "Start paying for my order", description = "Creates a payment at the provider (Cashfree or Razorpay) for the order's total. Open `checkoutUrl` in a browser to pay on the app's own checkout page, or use `checkoutData` with the provider's SDK in your own frontend. A new attempt is allowed after a failed one.")
    @ApiResponse(responseCode = "201", description = "Payment started, open the provider's checkout with checkoutData", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "The order isn't waiting for payment, or its 30 minutes to pay are over")
    @ApiResponse(responseCode = "502", description = "The payment provider refused or couldn't be reached")
    @PostMapping
    public ResponseEntity<PaymentResponseDTO> startPayment(@PathVariable UUID orderId,
                                                           @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException, InvalidOrderStateException, PaymentGatewayException {
        PaymentResponseDTO payment = paymentService.startPayment(userDetails.getUsername(), orderId);
        payment.setCheckoutUrl(checkoutUrl(payment.getPaymentId()));
        return ResponseEntity.status(HttpStatus.CREATED).body(payment);
    }

    @Operation(summary = "List the payment attempts of my order")
    @GetMapping
    public List<PaymentResponseDTO> getPayments(@PathVariable UUID orderId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException {
        List<PaymentResponseDTO> payments = paymentService.getPayments(userDetails.getUsername(), orderId);
        payments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.CREATED)
                .forEach(p -> p.setCheckoutUrl(checkoutUrl(p.getPaymentId())));
        return payments;
    }

    // the app's own checkout page, on the address this request came in on (the live domain behind
    // the load balancer, localhost on a laptop)
    private String checkoutUrl(UUID paymentId) {
        return ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/payments/checkout.html")
                .queryParam("payment", paymentId)
                .toUriString();
    }

    // the frontend calls this when the customer comes back from the provider's checkout
    @Operation(summary = "Confirm a payment after the checkout", description = "Call this when the customer comes back from the provider's checkout. The status is asked from the provider, not taken from the app, and the order becomes PAID when the money arrived. Safe to call more than once.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "502", description = "The payment provider couldn't be reached, try again")
    @PostMapping("/{paymentId}/verify")
    public PaymentResponseDTO verifyPayment(@PathVariable UUID orderId, @PathVariable UUID paymentId,
                                            @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException, PaymentNotFoundException, PaymentGatewayException {
        return paymentService.verifyPayment(userDetails.getUsername(), orderId, paymentId);
    }
}
