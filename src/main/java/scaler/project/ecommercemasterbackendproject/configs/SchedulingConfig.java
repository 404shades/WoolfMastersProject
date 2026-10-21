package scaler.project.ecommercemasterbackendproject.configs;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

import javax.sql.DataSource;

// Turns on the scheduled jobs (PaymentReconciler, OutboxRelay). With more than one instance of
// the app running, every instance would start the same job at the same time. ShedLock keeps one
// row per job in the shedlock table: the first instance takes it and runs, the others see it taken and skip.
// scheduling.enabled=false turns all of them off
// One job alone is turned off by setting its cron to "-"
@Configuration
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")
@ConditionalOnProperty(name = "scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {

    // usingDbTime: lock times come from the database clock, so instances whose clocks
    // differ a little still agree on when a lock ends
    @Bean
    public LockProvider lockProvider(DataSource dataSource) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(new JdbcTemplate(dataSource))
                .usingDbTime()
                .build());
    }
}
