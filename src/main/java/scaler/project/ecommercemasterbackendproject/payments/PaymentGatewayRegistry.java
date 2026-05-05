package scaler.project.ecommercemasterbackendproject.payments;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

// Spring gives us every PaymentGateway bean, they are found by name here.
// New payments use the default provider from payment.provider. A payment that already
// exists is always checked with the provider it was made with, even if the default changes.
@Component
public class PaymentGatewayRegistry {
    private final Map<String, PaymentGateway> gateways;
    private final PaymentGateway defaultGateway;

    public PaymentGatewayRegistry(List<PaymentGateway> gateways, @Value("${payment.provider}") String defaultProvider) {
        this.gateways = gateways.stream()
                .collect(Collectors.toMap(gateway -> gateway.name().toUpperCase(), Function.identity()));
        // fail on startup with a clear message, not on the first customer's payment
        this.defaultGateway = this.gateways.get(defaultProvider.toUpperCase());
        if (this.defaultGateway == null) {
            throw new IllegalStateException("payment.provider is " + defaultProvider
                    + " but there is no such payment gateway. Available: " + this.gateways.keySet());
        }
    }

    public PaymentGateway getDefault() {
        return defaultGateway;
    }

    // for webhooks, where the provider name comes from the url and may be anything
    public Optional<PaymentGateway> find(String provider) {
        return Optional.ofNullable(gateways.get(provider.toUpperCase()));
    }

    public PaymentGateway get(String provider) throws PaymentGatewayException {
        PaymentGateway gateway = gateways.get(provider.toUpperCase());
        if (gateway == null) {
            throw new PaymentGatewayException("No payment gateway configured for " + provider);
        }
        return gateway;
    }
}
