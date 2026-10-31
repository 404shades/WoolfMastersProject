package scaler.project.ecommercemasterbackendproject.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.payments.InvalidWebhookException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.services.PaymentService;

// Called by the payment providers, not by our users, so there is no jwt here so we have kept this endpint public
// The provider's signature is what proves the call is real. One url per provider:
// Cashfree's notify url is /payments/webhooks/cashfree
@RestController
@RequestMapping("/payments/webhooks")
@Tag(name = "Payment webhooks")
public class PaymentWebhookController {
    PaymentService paymentService;

    PaymentWebhookController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    // the body as a raw String: as described by payment providers razorpay/cashfree
    @Operation(summary = "Payment notification from a provider (cashfree, razorpay)", description = "Only the signature is trusted: once it checks out, the payment status is asked from the provider like verify does.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "401", description = "Signature missing or wrong")
    @PostMapping("/{provider}")
    public ResponseEntity<Void> receive(@PathVariable String provider,
                                        @RequestHeader HttpHeaders headers,
                                        @RequestBody(required = false) String rawBody)
            throws InvalidWebhookException, PaymentGatewayException {
        paymentService.handleWebhook(provider, headers, rawBody);
        return ResponseEntity.ok().build();
    }
}
