package scaler.project.ecommercemasterbackendproject.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventPublisher;
import scaler.project.ecommercemasterbackendproject.events.OrderEventType;
import scaler.project.ecommercemasterbackendproject.models.Order;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.Payment;
import scaler.project.ecommercemasterbackendproject.models.PaymentStatus;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.repositories.OrderRepository;
import scaler.project.ecommercemasterbackendproject.repositories.PaymentRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

// Closes orders that were never paid, so their stock goes back on sale. Without this an order
// nobody pays keeps its units forever, and a few unpaid orders could make a product "out of stock"
@Service
public class SelfOrderExpiryService implements OrderExpiryService {
    private static final Logger log = LoggerFactory.getLogger(SelfOrderExpiryService.class);

    OrderRepository orderRepository;
    PaymentRepository paymentRepository;
    PaymentService paymentService;
    UnpaidOrderCloser unpaidOrderCloser;
    OrderEventPublisher orderEventPublisher;
    OrderPaymentWindow paymentWindow;

    public SelfOrderExpiryService(OrderRepository orderRepository,
                                  PaymentRepository paymentRepository,
                                  PaymentService paymentService,
                                  UnpaidOrderCloser unpaidOrderCloser,
                                  OrderEventPublisher orderEventPublisher,
                                  OrderPaymentWindow paymentWindow) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.paymentService = paymentService;
        this.unpaidOrderCloser = unpaidOrderCloser;
        this.orderEventPublisher = orderEventPublisher;
        this.paymentWindow = paymentWindow;
    }

    // the candidates only. expireIfUnpaid decides for each one with the row locked
    @Override
    @Transactional(readOnly = true)
    public List<UUID> findOrdersPastPayBy() {
        return orderRepository.findIdsByStatusCreatedBefore(OrderStatus.PLACED, LocalDateTime.now().minus(paymentWindow.timeout()));
    }

    // The order row is locked first, the same lock payment (verify, webhook) and cancel take, so
    // none of them can change the order in the middle of this, and the status read is the latest.
    // Before giving up, payments still open are checked with their provider: money that arrived
    // without a webhook yet makes the order PAID here instead of expiring it.
    // If the provider can't be reached the exception rolls everything back and the order stays
    // PLACED for the next run: an order is never expired on a guess.
    // true when the order was expired
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean expireIfUnpaid(UUID orderId) throws PaymentGatewayException {
        Order order = orderRepository.findForUpdateBySysId(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.PLACED) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(paymentWindow.payBy(order))) {
            return false;
        }

        List<Payment> openPayments = paymentRepository.findAllByOrder_SysIdOrderByCreatedAtDesc(orderId).stream()
                .filter(p -> p.getStatus() == PaymentStatus.CREATED)
                .toList();
        // a payment is started, the customer may still be on the payment page
        if (!openPayments.isEmpty() && now.isBefore(paymentWindow.providerCloses(order))) {
            return false;
        }
        for (Payment payment : openPayments) {
            paymentService.refreshPayment(payment.getSysId());
        }
        if (order.getStatus() != OrderStatus.PLACED) {
            log.info("Order {} was paid just before it would expire, it is {} now", orderId, order.getStatus());
            return false;
        }

        // open payments stay CREATED: if money still arrives for one, the webhook or the
        // reconciler finds it and logs that the expired order needs a refund
        unpaidOrderCloser.close(order, OrderStatus.EXPIRED);
        orderEventPublisher.publish(OrderEvent.of(OrderEventType.ORDER_EXPIRED, order));
        log.info("Order {} expired, it wasn't paid in time", orderId);
        return true;
    }
}
