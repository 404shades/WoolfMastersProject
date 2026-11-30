package scaler.project.ecommercemasterbackendproject.payments;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.function.Function;
import java.util.stream.Collectors;

// Spring gives us every PaymentGateway bean, they are found by name here.
// New payments use the default provider from payment.provider (or a random one with RANDOM). A payment that already
// exists is always checked with the provider it was made with, even if the default changes.
@Component
public class PaymentGatewayRegistry {
    // payment.provider=RANDOM: every new payment goes to one of the real providers, picked at random
    // Each payment keeps the provider it was made with,
    // so verify, webhooks and the checkout page follow it like before
    public static final String RANDOM = "RANDOM";
    // test tool, never picked at random
    private static final String FAKE = "FAKE";

    private final Map<String, PaymentGateway> gateways;
    private final PaymentGateway defaultGateway;
    private final List<PaymentGateway> randomPool;
    private final Random random;

    @Autowired
    public PaymentGatewayRegistry(List<PaymentGateway> gateways, @Value("${payment.provider}") String defaultProvider) {
        this(gateways, defaultProvider, new Random());
    }

    // the random source is passed in so tests can pick deterministically
    PaymentGatewayRegistry(List<PaymentGateway> gateways, String defaultProvider, Random random) {
        this.gateways = gateways.stream()
                .collect(Collectors.toMap(gateway -> gateway.name().toUpperCase(), Function.identity()));
        this.random = random;

        if (RANDOM.equalsIgnoreCase(defaultProvider)) {
            this.defaultGateway = null;
            this.randomPool = this.gateways.entrySet().stream()
                    .filter(entry -> !FAKE.equals(entry.getKey()))
                    .sorted(Map.Entry.comparingByKey())
                    .map(Map.Entry::getValue)
                    .toList();
            if (this.randomPool.isEmpty()) {
                throw new IllegalStateException("payment.provider is RANDOM but there is no real payment gateway to pick from."
                        + " Available: " + this.gateways.keySet());
            }
            return;
        }

        // fail on startup with a clear message, not on the first customer's payment
        this.randomPool = List.of();
        this.defaultGateway = this.gateways.get(defaultProvider.toUpperCase());
        if (this.defaultGateway == null) {
            throw new IllegalStateException("payment.provider is " + defaultProvider
                    + " but there is no such payment gateway. Available: " + this.gateways.keySet() + " or " + RANDOM);
        }
    }

    // the provider for a new payment: the configured one, or a random real one with RANDOM
    public PaymentGateway getDefault() {
        if (defaultGateway != null) {
            return defaultGateway;
        }
        return randomPool.get(random.nextInt(randomPool.size()));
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
