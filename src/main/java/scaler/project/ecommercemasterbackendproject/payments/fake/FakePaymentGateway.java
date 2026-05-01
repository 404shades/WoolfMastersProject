package scaler.project.ecommercemasterbackendproject.payments.fake;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentRequest;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentResult;
import scaler.project.ecommercemasterbackendproject.payments.GatewayPaymentStatus;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGateway;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentStatusResult;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// A pretend provider for development mode and tests, no real money and no internet.
// It behaves like a real one: the customer "pays" on its side (FakePaymentController plays
// the provider's payment page)
// Only created when payment.fake.enabled=true, so it can't be used in production
@Component
@ConditionalOnProperty(name = "payment.fake.enabled", havingValue = "true")
public class FakePaymentGateway implements PaymentGateway {

    private final Map<String, FakeOrder> orders = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "FAKE";
    }

    @Override
    public CreatePaymentResult createPayment(CreatePaymentRequest request) {
        String providerOrderId = "fake_" + request.paymentId();
        orders.put(providerOrderId, new FakeOrder(request.amount()));
        return new CreatePaymentResult(providerOrderId,
                Map.of("payUrl", "/payments/fake/" + providerOrderId + "/complete"));
    }

    @Override
    public PaymentStatusResult fetchStatus(String providerOrderId) throws PaymentGatewayException {
        FakeOrder order = find(providerOrderId);
        return new PaymentStatusResult(order.status, order.paymentId, order.amountPaid, order.failureReason);
    }

    // what the customer does on the provider's page. amountPaid lets tests pretend the provider
    // reports a different amount than we asked for
    public void complete(String providerOrderId, boolean success, BigDecimal amountPaid) throws PaymentGatewayException {
        FakeOrder order = find(providerOrderId);
        if (success) {
            order.status = GatewayPaymentStatus.PAID;
            order.paymentId = "fakepay_" + System.nanoTime();
            order.amountPaid = amountPaid == null ? order.amount : amountPaid;
        } else {
            order.status = GatewayPaymentStatus.FAILED;
            order.failureReason = "Card declined (fake)";
        }
    }

    private FakeOrder find(String providerOrderId) throws PaymentGatewayException {
        FakeOrder order = orders.get(providerOrderId);
        if (order == null) {
            throw new PaymentGatewayException("Unknown fake order " + providerOrderId);
        }
        return order;
    }

    private static class FakeOrder {
        private final BigDecimal amount;
        private GatewayPaymentStatus status = GatewayPaymentStatus.PENDING;
        private String paymentId;
        private BigDecimal amountPaid;
        private String failureReason;

        private FakeOrder(BigDecimal amount) {
            this.amount = amount;
        }
    }
}
