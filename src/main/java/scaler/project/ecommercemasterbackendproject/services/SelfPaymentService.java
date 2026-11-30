package scaler.project.ecommercemasterbackendproject.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.PaymentResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.PublicCheckoutDTO;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventPublisher;
import scaler.project.ecommercemasterbackendproject.events.OrderEventType;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.PaymentNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.CustomerProfile;
import scaler.project.ecommercemasterbackendproject.models.Order;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.Payment;
import scaler.project.ecommercemasterbackendproject.models.PaymentStatus;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentRequest;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentResult;
import scaler.project.ecommercemasterbackendproject.payments.InvalidWebhookException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGateway;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayRegistry;
import scaler.project.ecommercemasterbackendproject.payments.PaymentStatusResult;
import scaler.project.ecommercemasterbackendproject.payments.PaymentWebhookEvent;
import scaler.project.ecommercemasterbackendproject.repositories.CustomerProfileRepository;
import scaler.project.ecommercemasterbackendproject.repositories.OrderRepository;
import scaler.project.ecommercemasterbackendproject.repositories.PaymentRepository;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// The payment rules, the same for every provider. The provider itself is behind PaymentGateway,
// this class never knows if it is talking to Cashfree, Razorpay or the fake one.
@Service
public class SelfPaymentService implements PaymentService {
    private static final Logger log = LoggerFactory.getLogger(SelfPaymentService.class);

    PaymentRepository paymentRepository;
    OrderRepository orderRepository;
    PaymentGatewayRegistry gatewayRegistry;
    CustomerProfileRepository customerProfileRepository;
    OrderEventPublisher orderEventPublisher;
    OrderPaymentWindow paymentWindow;
    String currency;

    public SelfPaymentService(PaymentRepository paymentRepository,
                              OrderRepository orderRepository,
                              PaymentGatewayRegistry gatewayRegistry,
                              CustomerProfileRepository customerProfileRepository,
                              OrderEventPublisher orderEventPublisher,
                              OrderPaymentWindow paymentWindow,
                              @Value("${payment.currency}") String currency) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.gatewayRegistry = gatewayRegistry;
        this.customerProfileRepository = customerProfileRepository;
        this.orderEventPublisher = orderEventPublisher;
        this.paymentWindow = paymentWindow;
        this.currency = currency;
    }

    // Only for a PLACED order of this customer. The amount comes from the order, the request
    // can't change it. A new attempt is allowed after a failed one, every attempt is its own row.
    // The order row stays locked while the provider is called, so two clicks on "pay" one after
    // another wait for each other instead of racing.
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentResponseDTO startPayment(String email, UUID orderId)
            throws OrderNotFoundException, InvalidOrderStateException, PaymentGatewayException {
        Order order = lockedOwnOrder(email, orderId);
        if (order.getStatus() != OrderStatus.PLACED) {
            throw new InvalidOrderStateException("This order is " + order.getStatus() + ", it can't be paid");
        }
        // the time to pay is over, OrderExpiryJob will close it and release the stock
        if (LocalDateTime.now().isAfter(paymentWindow.payBy(order))) {
            throw new InvalidOrderStateException("The time to pay for this order is over, please place the order again");
        }

        PaymentGateway gateway = gatewayRegistry.getDefault();
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setProvider(gateway.name());
        payment.setAmount(order.getTotalAmount());
        payment.setCurrency(currency);
        payment = paymentRepository.save(payment);

        CreatePaymentResult result = gateway.createPayment(new CreatePaymentRequest(
                payment.getSysId(), order.getSysId(), payment.getAmount(), currency,
                order.getUser().getSysId(), order.getUser().getName(), order.getUser().getEmail(), customerPhone(email),
                paymentWindow.providerCloses(order).atZone(ZoneId.systemDefault()).toOffsetDateTime()));
        payment.setProviderOrderId(result.providerOrderId());

        PaymentResponseDTO response = PaymentResponseDTO.from(payment);
        response.setCheckoutData(result.checkoutData());
        return response;
    }

    // Called after the customer comes back from the provider's checkout. We don't believe the
    // browser, we ask the provider ourselves. A payment that is already final is just returned,
    // so calling this twice is safe.
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentResponseDTO verifyPayment(String email, UUID orderId, UUID paymentId)
            throws OrderNotFoundException, PaymentNotFoundException, PaymentGatewayException {
        Order order = lockedOwnOrder(email, orderId);
        Payment payment = paymentRepository.findBySysIdAndOrder_SysId(paymentId, orderId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));
        refresh(order, payment);
        return PaymentResponseDTO.from(payment);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentResponseDTO> getPayments(String email, UUID orderId) throws OrderNotFoundException {
        orderRepository.findBySysIdAndUser_Email(orderId, email).orElseThrow(() -> new OrderNotFoundException(orderId));
        return paymentRepository.findAllByOrder_SysIdOrderByCreatedAtDesc(orderId).stream()
                .map(PaymentResponseDTO::from)
                .toList();
    }

    // A webhook is only a hint that something happened. Once the signature checks out we look
    // the payment up and ask the provider, exactly like verify, so a fake or replayed webhook
    // can't mark anything paid. A webhook for a payment we don't know is ignored, not an error,
    // otherwise the provider would keep sending it again.
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleWebhook(String provider, HttpHeaders headers, String rawBody)
            throws InvalidWebhookException, PaymentGatewayException {
        PaymentGateway gateway = gatewayRegistry.find(provider)
                .orElseThrow(() -> new InvalidWebhookException("No payment gateway called " + provider));
        PaymentWebhookEvent event = gateway.parseWebhook(headers, rawBody);
        UUID paymentId = paymentRepository.findIdByProviderOrder(gateway.name(), event.providerOrderId()).orElse(null);
        if (paymentId == null) {
            log.info("{} webhook for unknown provider order {}, ignored", gateway.name(), event.providerOrderId());
            return;
        }
        refreshPayment(paymentId);
        // shows that webhooks arrive and what they led to (the outcome comes from the provider, not the webhook body)
        paymentRepository.findById(paymentId).ifPresent(payment -> log.info(
                "{} webhook for payment {} (provider order {}): payment {}, order {}",
                gateway.name(), paymentId, event.providerOrderId(), payment.getStatus(), payment.getOrder().getStatus()));
    }

    // used by the webhook and by PaymentReconciler, so there is no customer to check here
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void refreshPayment(UUID paymentId) throws PaymentGatewayException {
        UUID orderId = paymentRepository.findOrderIdById(paymentId).orElse(null);
        if (orderId == null) {
            return;
        }
        Order order = orderRepository.findForUpdateBySysId(orderId).orElseThrow();
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        refresh(order, payment);
    }

    // The public checkout page (/payments/checkout.html?payment=<id>). The payment id is a random
    // UUID only the customer got (in startPayment's checkoutUrl), it works like a payment link.
    // The provider's window opens only while the payment can still be paid
    @Override
    @Transactional(readOnly = true)
    public PublicCheckoutDTO getCheckout(UUID paymentId) throws PaymentNotFoundException, PaymentGatewayException {
        Payment payment = paymentRepository.findById(paymentId).orElseThrow(() -> new PaymentNotFoundException(paymentId));
        Order order = payment.getOrder();
        boolean payable = payment.getStatus() == PaymentStatus.CREATED
                && order.getStatus() == OrderStatus.PLACED
                && LocalDateTime.now().isBefore(paymentWindow.providerCloses(order));
        Map<String, String> checkoutData = payable
                ? gatewayRegistry.get(payment.getProvider()).checkoutData(payment.getProviderOrderId(), payment.getAmount(), payment.getCurrency())
                : null;
        return checkout(payment, checkoutData);
    }

    // The page polls this after the provider's window closes. The server asks the provider itself,
    // like verify and the webhook, so nothing the browser says is trusted. A payment that is
    // already final is answered from our own data
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PublicCheckoutDTO refreshCheckout(UUID paymentId) throws PaymentNotFoundException, PaymentGatewayException {
        if (paymentRepository.findOrderIdById(paymentId).isEmpty()) {
            throw new PaymentNotFoundException(paymentId);
        }
        refreshPayment(paymentId);
        Payment payment = paymentRepository.findById(paymentId).orElseThrow(() -> new PaymentNotFoundException(paymentId));
        return checkout(payment, null);
    }

    private PublicCheckoutDTO checkout(Payment payment, Map<String, String> checkoutData) {
        Order order = payment.getOrder();
        return new PublicCheckoutDTO(
                payment.getSysId(),
                "#" + order.getSysId().toString().substring(0, 8).toUpperCase(),
                payment.getProvider(),
                payment.getStatus(),
                order.getStatus(),
                payment.getAmount(),
                payment.getCurrency(),
                paymentWindow.providerCloses(order).atZone(ZoneId.systemDefault()).toOffsetDateTime(),
                payment.getFailureReason(),
                checkoutData);
    }

    // CREATED payments in a time window: old enough that a webhook should have come,
    // young enough that the provider can still finish them
    @Override
    @Transactional(readOnly = true)
    public List<UUID> findUnfinishedPayments(Duration olderThan, Duration notOlderThan) {
        LocalDateTime now = LocalDateTime.now();
        return paymentRepository.findIdsByStatusCreatedBetween(PaymentStatus.CREATED,
                now.minus(notOlderThan), now.minus(olderThan));
    }

    // Shared by verify, webhook and the fallback job. The order is already locked and the payment
    // read after that, so its status is the latest one: when a verify and a webhook come together,
    // the second one waits, then finds the payment final and leaves it alone.
    private void refresh(Order order, Payment payment) throws PaymentGatewayException {
        if (payment.getStatus() != PaymentStatus.CREATED) {
            return;
        }
        PaymentGateway gateway = gatewayRegistry.get(payment.getProvider());
        apply(order, payment, gateway.fetchStatus(payment.getProviderOrderId()));
    }

    // The one place where a provider's answer changes our data.
    private void apply(Order order, Payment payment, PaymentStatusResult result) {
        switch (result.status()) {
            case PENDING -> {
                // customer hasn't finished yet, nothing changes
            }
            case FAILED -> {
                payment.setStatus(PaymentStatus.FAILED);
                payment.setFailureReason(result.failureReason());
            }
            case PAID -> {
                // the provider has to report exactly the amount we asked for
                if (result.amountPaid() == null || result.amountPaid().compareTo(payment.getAmount()) != 0) {
                    log.error("Payment {} amount mismatch: expected {}, provider reported {}",
                            payment.getSysId(), payment.getAmount(), result.amountPaid());
                    payment.setStatus(PaymentStatus.FAILED);
                    payment.setFailureReason("Amount mismatch, expected " + payment.getAmount() + " but provider reported " + result.amountPaid());
                    return;
                }
                payment.setStatus(PaymentStatus.SUCCESS);
                payment.setProviderPaymentId(result.providerPaymentId());
                if (order.getStatus() == OrderStatus.PLACED) {
                    order.setStatus(OrderStatus.PAID);
                    // verify, webhook and the cron job all come through here, and only the first
                    // one finds the order PLACED, so the customer gets one "paid" email
                    orderEventPublisher.publish(OrderEvent.of(OrderEventType.ORDER_PAID, order));
                } else {
                    // money arrived for an order that was cancelled or already paid by another
                    // attempt. it has to be refunded
                    log.warn("Payment {} succeeded but order {} is {}, needs a refund",
                            payment.getSysId(), order.getSysId(), order.getStatus());
                }
            }
        }
    }

    private String customerPhone(String email) {
        return customerProfileRepository.findByUser_Email(email)
                .map(CustomerProfile::getPhone)
                .orElse(null);
    }

    // someone else's order gives "not found", like for orders
    private Order lockedOwnOrder(String email, UUID orderId) throws OrderNotFoundException {
        return orderRepository.findForUpdateBySysId(orderId)
                .filter(order -> order.getUser().getEmail().equals(email))
                .orElseThrow(() -> new OrderNotFoundException(orderId));
    }
}
