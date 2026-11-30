package scaler.project.ecommercemasterbackendproject.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.dtos.PublicCheckoutDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.PaymentNotFoundException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.services.PaymentService;

import java.util.UUID;

// Used by the app's own checkout page (/payments/checkout.html?payment=<id>), no login needed:
// the payment id is a random UUID only the customer got from startPayment, like a payment link
@RestController
@RequestMapping("/payments/checkout")
@Tag(name = "Payments")
public class PaymentCheckoutController {
    PaymentService paymentService;

    PaymentCheckoutController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Operation(summary = "Checkout details of a payment (public, used by the checkout page)",
            description = "Amount, status and what the provider's payment window needs. Nothing about the customer. "
                    + "`checkoutData` is empty once the payment can't be paid any more.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "502", description = "The payment provider couldn't be reached")
    @GetMapping("/{paymentId}")
    public PublicCheckoutDTO getCheckout(@PathVariable UUID paymentId) throws PaymentNotFoundException, PaymentGatewayException {
        return paymentService.getCheckout(paymentId);
    }

    @Operation(summary = "Check a payment with the provider (public, used by the checkout page)",
            description = "The server asks the provider, the order becomes PAID when the money arrived. "
                    + "Same result as verify and the webhook, nothing from the browser is trusted.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "502", description = "The payment provider couldn't be reached, try again")
    @PostMapping("/{paymentId}/refresh")
    public PublicCheckoutDTO refresh(@PathVariable UUID paymentId) throws PaymentNotFoundException, PaymentGatewayException {
        return paymentService.refreshCheckout(paymentId);
    }
}
