package scaler.project.ecommercemasterbackendproject.services;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;

import java.util.List;
import java.util.UUID;

// Every minute (order.expiry.cron): unpaid orders past their time to pay are closed and their
// stock released. Turn it off with order.expiry.cron=-
@Component
public class OrderExpiryJob {
    private static final Logger log = LoggerFactory.getLogger(OrderExpiryJob.class);

    OrderExpiryService orderExpiryService;

    public OrderExpiryJob(OrderExpiryService orderExpiryService) {
        this.orderExpiryService = orderExpiryService;
    }

    @Scheduled(cron = "${order.expiry.cron}", zone = "${order.expiry.zone}")
    @SchedulerLock(name = "orderExpiry", lockAtMostFor = "PT5M")
    public void run() {
        int expired = expireUnpaidOrders();
        if (expired > 0) {
            log.info("Expired {} unpaid orders", expired);
        }
    }

    // each order on its own, a provider error for one must not stop the others
    public int expireUnpaidOrders() {
        List<UUID> candidates = orderExpiryService.findOrdersPastPayBy();
        int expired = 0;
        for (UUID orderId : candidates) {
            try {
                if (orderExpiryService.expireIfUnpaid(orderId)) {
                    expired++;
                }
            } catch (PaymentGatewayException | RuntimeException e) {
                log.warn("Could not check order {} for expiry, trying again next run: {}", orderId, e.getMessage());
            }
        }
        return expired;
    }
}
