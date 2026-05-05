package scaler.project.ecommercemasterbackendproject.configs;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// turns on @Scheduled jobs (PaymentReconciler).
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "payment.reconcile.enabled", havingValue = "true")
public class SchedulingConfig {
}
