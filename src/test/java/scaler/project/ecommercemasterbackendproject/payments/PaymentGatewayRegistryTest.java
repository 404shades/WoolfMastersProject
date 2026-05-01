package scaler.project.ecommercemasterbackendproject.payments;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PaymentGatewayRegistryTest {

    @Test
    void picksTheConfiguredDefaultAndFindsOthersByName() throws Exception {
        PaymentGateway cashfree = gateway("CASHFREE");
        PaymentGateway razorpay = gateway("RAZORPAY");
        PaymentGatewayRegistry registry = new PaymentGatewayRegistry(List.of(cashfree, razorpay), "cashfree");

        assertSame(cashfree, registry.getDefault());
        assertSame(razorpay, registry.get("RAZORPAY"));
        assertThrows(PaymentGatewayException.class, () -> registry.get("PAYU"));
    }

    @Test
    void unknownDefaultStopsTheAppFromStarting() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> new PaymentGatewayRegistry(List.of(gateway("FAKE")), "CASHFREE"));
        assertTrue(e.getMessage().contains("CASHFREE"));
    }

    private PaymentGateway gateway(String name) {
        return new PaymentGateway() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public CreatePaymentResult createPayment(CreatePaymentRequest request) {
                return new CreatePaymentResult(name + "-order", Map.of());
            }

            @Override
            public PaymentStatusResult fetchStatus(String providerOrderId) {
                return new PaymentStatusResult(GatewayPaymentStatus.PENDING, null, null, null);
            }
        };
    }
}
