package scaler.project.ecommercemasterbackendproject.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.PaymentResponseDTO;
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
import scaler.project.ecommercemasterbackendproject.payments.PaymentGateway;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayRegistry;
import scaler.project.ecommercemasterbackendproject.payments.PaymentStatusResult;
import scaler.project.ecommercemasterbackendproject.repositories.CustomerProfileRepository;
import scaler.project.ecommercemasterbackendproject.repositories.OrderRepository;
import scaler.project.ecommercemasterbackendproject.repositories.PaymentRepository;

import java.util.List;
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
    String currency;

    public SelfPaymentService(PaymentRepository paymentRepository,
                              OrderRepository orderRepository,
                              PaymentGatewayRegistry gatewayRegistry,
                              CustomerProfileRepository customerProfileRepository,
                              @Value("${payment.currency}") String currency) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.gatewayRegistry = gatewayRegistry;
        this.customerProfileRepository = customerProfileRepository;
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

        PaymentGateway gateway = gatewayRegistry.getDefault();
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setProvider(gateway.name());
        payment.setAmount(order.getTotalAmount());
        payment.setCurrency(currency);
        payment = paymentRepository.save(payment);

        CreatePaymentResult result = gateway.createPayment(new CreatePaymentRequest(
                payment.getSysId(), order.getSysId(), payment.getAmount(), currency,
                order.getUser().getSysId(), order.getUser().getName(), order.getUser().getEmail(), customerPhone(email)));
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
        if (payment.getStatus() != PaymentStatus.CREATED) {
            return PaymentResponseDTO.from(payment);
        }

        PaymentGateway gateway = gatewayRegistry.get(payment.getProvider());
        apply(order, payment, gateway.fetchStatus(payment.getProviderOrderId()));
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

    // The one place where a provider's answer changes our data. The webhook in the next phase
    // will use it too, so both paths follow exactly the same rules.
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
                } else {
                    // money arrived for an order that was cancelled or already paid by another
                    // attempt. it has to be refunded, that comes with refunds in a later phase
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
