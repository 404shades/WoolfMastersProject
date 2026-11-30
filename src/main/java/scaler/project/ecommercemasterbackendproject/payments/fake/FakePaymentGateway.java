package scaler.project.ecommercemasterbackendproject.payments.fake;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentRequest;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentResult;
import scaler.project.ecommercemasterbackendproject.payments.GatewayPaymentStatus;
import scaler.project.ecommercemasterbackendproject.payments.InvalidWebhookException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGateway;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentStatusResult;
import scaler.project.ecommercemasterbackendproject.payments.PaymentWebhookEvent;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// A pretend provider for development mode and tests, no real money and no internet.
// It behaves like a real one: the customer "pays" on its side (FakePaymentController plays
// the provider's payment page)
// Only created when payment.fake.enabled=true, so it can't be used in production
@Component
@ConditionalOnProperty(name = "payment.fake.enabled", havingValue = "true")
public class FakePaymentGateway implements PaymentGateway {

    public static final String SIGNATURE_HEADER = "x-fake-signature";
    // fixed and public on purpose: this provider only exists in development
    private static final String WEBHOOK_SECRET = "fake-webhook-secret";

    private final Map<String, FakeOrder> orders = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "FAKE";
    }

    @Override
    public Map<String, String> checkoutData(String providerOrderId, BigDecimal amount, String currency) {
        return Map.of("payUrl", "/payments/fake/" + providerOrderId + "/complete");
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

    // Webhooks work like a real provider's, with a simple signature: hex(HMAC-SHA256(body, secret)).
    // The body is just the provider order id, tests send it to /payments/webhooks/fake
    @Override
    public PaymentWebhookEvent parseWebhook(HttpHeaders headers, String rawBody) throws InvalidWebhookException {
        String signature = headers.getFirst(SIGNATURE_HEADER);
        if (signature == null || rawBody == null
                || !MessageDigest.isEqual(sign(rawBody).getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidWebhookException("Fake webhook signature doesn't match");
        }
        return new PaymentWebhookEvent(rawBody.trim());
    }

    public static String sign(String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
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
