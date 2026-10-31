package scaler.project.ecommercemasterbackendproject.payments.fake;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;

import java.math.BigDecimal;

// a test tool, not part of the real API, so it is left out of the API docs
@Hidden
@RestController
@RequestMapping("/payments/fake")
@ConditionalOnProperty(name = "payment.fake.enabled", havingValue = "true")
public class FakePaymentController {
    FakePaymentGateway fakePaymentGateway;

    FakePaymentController(FakePaymentGateway fakePaymentGateway) {
        this.fakePaymentGateway = fakePaymentGateway;
    }

    @PostMapping("/{providerOrderId}/complete")
    public ResponseEntity<Void> complete(@PathVariable String providerOrderId, @RequestBody FakeCompleteRequest request)
            throws PaymentGatewayException {
        fakePaymentGateway.complete(providerOrderId, request.success(), request.amountPaid());
        return ResponseEntity.noContent().build();
    }

    public record FakeCompleteRequest(boolean success, BigDecimal amountPaid) {
    }
}
