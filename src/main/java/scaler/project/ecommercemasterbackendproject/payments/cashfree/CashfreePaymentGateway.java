package scaler.project.ecommercemasterbackendproject.payments.cashfree;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentRequest;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentResult;
import scaler.project.ecommercemasterbackendproject.payments.GatewayPaymentStatus;
import scaler.project.ecommercemasterbackendproject.payments.InvalidPaymentRequestException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGateway;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentStatusResult;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

// Cashfree Payment Gateway 
// The frontend opens Cashfree's checkout with the payment_session_id we hand back.
@Component
public class CashfreePaymentGateway implements PaymentGateway {
    private static final Logger log = LoggerFactory.getLogger(CashfreePaymentGateway.class);

    private final RestClient restClient;
    private final String environment;

    @Autowired
    public CashfreePaymentGateway(RestClient.Builder builder,
                                  @Value("${cashfree.base-url}") String baseUrl,
                                  @Value("${cashfree.client-id}") String clientId,
                                  @Value("${cashfree.client-secret}") String clientSecret,
                                  @Value("${cashfree.api-version}") String apiVersion) {
        this(builder.requestFactory(timeouts()).build(), baseUrl, clientId, clientSecret, apiVersion);
    }

    // used by the tests with a fake Cashfree server
    CashfreePaymentGateway(RestClient restClient, String baseUrl, String clientId, String clientSecret, String apiVersion) {
        this.restClient = restClient.mutate()
                .baseUrl(baseUrl)
                .defaultHeader("x-client-id", clientId)
                .defaultHeader("x-client-secret", clientSecret)
                .defaultHeader("x-api-version", apiVersion)
                .build();
        // the frontend sdk(Mobile app or web app) needs to know which one: Cashfree({ mode: "sandbox" | "production" })
        this.environment = baseUrl.contains("sandbox") ? "sandbox" : "production";
    }

    @Override
    public String name() {
        return "CASHFREE";
    }

    // Our payment id is used as Cashfree's order_id
    // so every payment can be found at Cashfree by our own id, and the same id can never be
    // charged twice: Cashfree refuses a second order with an id it already has.
    @Override
    public CreatePaymentResult createPayment(CreatePaymentRequest request) throws PaymentGatewayException {
        CreateOrderRequest body = new CreateOrderRequest(
                request.paymentId().toString(),
                request.amount(),
                request.currency(),
                new CustomerDetails(
                        request.customerId().toString().replace("-", ""),
                        cashfreePhone(request.customerPhone()),
                        request.customerEmail(),
                        request.customerName()),
                "Order " + request.orderId(),
                Map.of("orderId", request.orderId().toString()));
        try {
            CashfreeOrder order = restClient.post()
                    .uri("/orders")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("x-idempotency-key", request.paymentId().toString())
                    .body(body)
                    .retrieve()
                    .body(CashfreeOrder.class);
            if (order == null || order.paymentSessionId() == null) {
                throw new PaymentGatewayException("Cashfree create order returned no payment_session_id");
            }
            return new CreatePaymentResult(order.orderId(), Map.of(
                    "paymentSessionId", order.paymentSessionId(),
                    "cfOrderId", String.valueOf(order.cfOrderId()),
                    "environment", environment));
        } catch (RestClientResponseException e) {
            throw translate("create order", e);
        } catch (RestClientException e) {
            throw new PaymentGatewayException("Could not reach Cashfree to create order", e);
        }
    }

    // Cashfree's ORDER status is what counts, not single attempts: inside one checkout a customer
    // can fail with a card and then pay with UPI. ACTIVE means "not paid yet, still possible".
    @Override
    public PaymentStatusResult fetchStatus(String providerOrderId) throws PaymentGatewayException {
        try {
            CashfreeOrder order = restClient.get()
                    .uri("/orders/{orderId}", providerOrderId)
                    .retrieve()
                    .body(CashfreeOrder.class);
            if (order == null) {
                throw new PaymentGatewayException("Cashfree get order returned nothing for " + providerOrderId);
            }
            return switch (order.orderStatus()) {
                case "PAID" -> paidResult(providerOrderId);
                case "EXPIRED" -> failed("Payment time ran out before it was paid");
                case "TERMINATED", "TERMINATION_REQUESTED" -> failed("Payment was cancelled at Cashfree");
                default -> new PaymentStatusResult(GatewayPaymentStatus.PENDING, null, null, null);
            };
        } catch (RestClientResponseException e) {
            throw translate("get order", e);
        } catch (RestClientException e) {
            throw new PaymentGatewayException("Could not reach Cashfree to get order", e);
        }
    }

    // the order says PAID, the successful attempt has the amount and Cashfree's payment id
    private PaymentStatusResult paidResult(String providerOrderId) throws PaymentGatewayException {
        List<CashfreePayment> payments = restClient.get()
                .uri("/orders/{orderId}/payments", providerOrderId)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return (payments == null ? List.<CashfreePayment>of() : payments).stream()
                .filter(payment -> "SUCCESS".equals(payment.paymentStatus()))
                .findFirst()
                .map(payment -> new PaymentStatusResult(GatewayPaymentStatus.PAID,
                        String.valueOf(payment.cfPaymentId()), payment.paymentAmount(), null))
                .orElse(new PaymentStatusResult(GatewayPaymentStatus.PENDING, null, null, null));
    }

    private PaymentStatusResult failed(String reason) {
        return new PaymentStatusResult(GatewayPaymentStatus.FAILED, null, null, reason);
    }

    // Cashfree needs a phone number: 10 digits, or with a "+" country code (+919876543210)
    private String cashfreePhone(String phone) throws InvalidPaymentRequestException {
        if (phone == null || phone.isBlank()) {
            throw new InvalidPaymentRequestException("Add a phone number to your profile before paying");
        }
        String digits = phone.replaceAll("[\\s-]", "");
        if (digits.matches("\\d{10}") || digits.matches("\\+\\d{11,15}")) {
            return digits;
        }
        throw new InvalidPaymentRequestException("The phone number in your profile can't be used for payment, use 10 digits or +country code");
    }

    // 400/422 are about the payment itself examople: amount is below 1 INR or invalid details), the customer can act on them by modfying details.
    // anything else (401 wrong keys, 429, 5xx) is our setup or Cashfree's problem, so only logged into console
    private PaymentGatewayException translate(String action, RestClientResponseException e) {
        Map<?, ?> error = errorBody(e);
        log.warn("Cashfree {} failed with {}: {}", action, e.getStatusCode(), error);
        if (e.getStatusCode().value() == HttpStatus.BAD_REQUEST.value()
                || e.getStatusCode().value() == HttpStatus.UNPROCESSABLE_ENTITY.value()) {
            return new InvalidPaymentRequestException("Payment provider refused the payment: " + error.get("message"));
        }
        return new PaymentGatewayException("Cashfree " + action + " failed with " + e.getStatusCode() + ": " + error.get("code"));
    }

    private Map<?, ?> errorBody(RestClientResponseException e) {
        try {
            Map<?, ?> body = e.getResponseBodyAs(Map.class);
            return body == null ? Map.of() : body;
        } catch (RuntimeException parseError) {
            return Map.of("message", e.getResponseBodyAsString());
        }
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));
        return factory;
    }


    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreateOrderRequest(@JsonProperty("order_id") String orderId,
                              @JsonProperty("order_amount") BigDecimal orderAmount,
                              @JsonProperty("order_currency") String orderCurrency,
                              @JsonProperty("customer_details") CustomerDetails customerDetails,
                              @JsonProperty("order_note") String orderNote,
                              @JsonProperty("order_tags") Map<String, String> orderTags) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CustomerDetails(@JsonProperty("customer_id") String customerId,
                           @JsonProperty("customer_phone") String customerPhone,
                           @JsonProperty("customer_email") String customerEmail,
                           @JsonProperty("customer_name") String customerName) {
    }

    record CashfreeOrder(@JsonProperty("cf_order_id") Object cfOrderId,
                         @JsonProperty("order_id") String orderId,
                         @JsonProperty("order_status") String orderStatus,
                         @JsonProperty("payment_session_id") String paymentSessionId) {
    }

    record CashfreePayment(@JsonProperty("cf_payment_id") Object cfPaymentId,
                           @JsonProperty("payment_status") String paymentStatus,
                           @JsonProperty("payment_amount") BigDecimal paymentAmount) {
    }
}
