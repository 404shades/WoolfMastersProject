package scaler.project.ecommercemasterbackendproject.payments;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import scaler.project.ecommercemasterbackendproject.services.PaymentService;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

// The fallback for lost webhooks (in case our server was down, network error, wrong notify url):
// every few minutes, payments that are still CREATED are checked with their provider.
// It runs only when payment.reconcile.enabled=true is set to true in application.properties
@Component
public class PaymentReconciler {
    private static final Logger log = LoggerFactory.getLogger(PaymentReconciler.class);

    PaymentService paymentService;
    Duration minAge;
    Duration maxAge;

    public PaymentReconciler(PaymentService paymentService,
                             @Value("${payment.reconcile.min-age}") Duration minAge,
                             @Value("${payment.reconcile.max-age}") Duration maxAge) {
        this.paymentService = paymentService;
        this.minAge = minAge;
        this.maxAge = maxAge;
    }

    @Scheduled(fixedDelayString = "${payment.reconcile.interval}", initialDelayString = "${payment.reconcile.interval}")
    public void reconcile() {
        List<UUID> payments = paymentService.findUnfinishedPayments(minAge, maxAge);
        int failed = 0;
        for (UUID paymentId : payments) {
            // each payment on its own, one provider error must not stop the others
            try {
                paymentService.refreshPayment(paymentId);
            } catch (PaymentGatewayException | RuntimeException e) {
                failed++;
                log.warn("Could not check payment {}: {}", paymentId, e.getMessage());
            }
        }
        if (!payments.isEmpty()) {
            log.info("Checked {} unfinished payments, {} could not be checked", payments.size(), failed);
        }
    }
}
