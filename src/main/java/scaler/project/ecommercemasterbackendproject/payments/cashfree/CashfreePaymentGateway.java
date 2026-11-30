package scaler.project.ecommercemasterbackendproject.payments.cashfree;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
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
import scaler.project.ecommercemasterbackendproject.payments.InvalidWebhookException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGateway;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentStatusResult;
import scaler.project.ecommercemasterbackendproject.payments.PaymentWebhookEvent;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;

// Cashfree Payment Gateway 
// The frontend opens Cashfree's checkout with the payment_session_id we hand back.
@Component
public class CashfreePaymentGateway implements PaymentGateway {
    private static final Logger log = LoggerFactory.getLogger(CashfreePaymentGateway.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestClient restClient;
    private final String environment;
    private final String clientSecret;
    private final String notifyUrl;
    private final String defaultPhone;

    @Autowired
    public CashfreePaymentGateway(RestClient.Builder builder,
                                  @Value("${cashfree.base-url}") String baseUrl,
                                  @Value("${cashfree.client-id}") String clientId,
                                  @Value("${cashfree.client-secret}") String clientSecret,
                                  @Value("${cashfree.api-version}") String apiVersion,
                                  @Value("${cashfree.notify-url}") String notifyUrl,
                                  @Value("${cashfree.default-phone}") String defaultPhone) {
        this(builder.requestFactory(timeouts()).build(), baseUrl, clientId, clientSecret, apiVersion, notifyUrl, defaultPhone);
    }

    // used by the tests with a fake Cashfree server
    CashfreePaymentGateway(RestClient restClient, String baseUrl, String clientId, String clientSecret, String apiVersion,
                           String notifyUrl, String defaultPhone) {
        this.restClient = restClient.mutate()
                .baseUrl(baseUrl)
                .defaultHeader("x-client-id", clientId)
                .defaultHeader("x-client-secret", clientSecret)
                .defaultHeader("x-api-version", apiVersion)
                .build();
        // the frontend sdk(Mobile app or web app) needs to know which one: Cashfree({ mode: "sandbox" | "production" })
        this.environment = baseUrl.contains("sandbox") ? "sandbox" : "production";
        // webhooks are signed with the same secret key the api uses
        this.clientSecret = clientSecret;
        // Cashfree only calls https urls. empty means: webhooks are set up in the dashboard, or not used
        this.notifyUrl = notifyUrl == null || notifyUrl.isBlank() ? null : notifyUrl;
        // used when the customer has no phone in their profile, so a reviewer can pay without adding one.
        // empty means: the customer must add a phone number first
        this.defaultPhone = defaultPhone == null || defaultPhone.isBlank() ? null : defaultPhone;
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
                Map.of("orderId", request.orderId().toString()),
                notifyUrl == null ? null : new OrderMeta(notifyUrl),
                expiryTime(request.payBefore()));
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
        return switch (getOrder(providerOrderId).orderStatus()) {
            case "PAID" -> paidResult(providerOrderId);
            case "EXPIRED" -> failed("Payment time ran out before it was paid");
            case "TERMINATED", "TERMINATION_REQUESTED" -> failed("Payment was cancelled at Cashfree");
            default -> new PaymentStatusResult(GatewayPaymentStatus.PENDING, null, null, null);
        };
    }

    // the payment session isn't stored on our side, Cashfree gives it again with the order
    @Override
    public Map<String, String> checkoutData(String providerOrderId, BigDecimal amount, String currency)
            throws PaymentGatewayException {
        CashfreeOrder order = getOrder(providerOrderId);
        if (order.paymentSessionId() == null) {
            throw new PaymentGatewayException("Cashfree returned no payment_session_id for " + providerOrderId);
        }
        return Map.of(
                "paymentSessionId", order.paymentSessionId(),
                "cfOrderId", String.valueOf(order.cfOrderId()),
                "environment", environment);
    }

    private CashfreeOrder getOrder(String providerOrderId) throws PaymentGatewayException {
        try {
            CashfreeOrder order = restClient.get()
                    .uri("/orders/{orderId}", providerOrderId)
                    .retrieve()
                    .body(CashfreeOrder.class);
            if (order == null) {
                throw new PaymentGatewayException("Cashfree get order returned nothing for " + providerOrderId);
            }
            return order;
        } catch (RestClientResponseException e) {
            throw translate("get order", e);
        } catch (RestClientException e) {
            throw new PaymentGatewayException("Could not reach Cashfree to get order", e);
        }
    }

    // Cashfree signs every webhook: base64(HMAC-SHA256(x-webhook-timestamp + raw body, secret key)).
    // The raw body exactly as received is needed, json read and written again would not match.
    // No time limit on the timestamp: Cashfree retries failed deliveries later with the same
    // signature, and replaying one is harmless because we only use it to ask Cashfree again.
    @Override
    public PaymentWebhookEvent parseWebhook(HttpHeaders headers, String rawBody) throws InvalidWebhookException {
        String signature = headers.getFirst("x-webhook-signature");
        String timestamp = headers.getFirst("x-webhook-timestamp");
        if (signature == null || timestamp == null || rawBody == null) {
            throw new InvalidWebhookException("Cashfree webhook without signature headers");
        }
        byte[] expected = Base64.getEncoder().encode(hmacSha256(timestamp + rawBody));
        // compared in constant time, so the response time doesn't leak how much of it was right
        if (!MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidWebhookException("Cashfree webhook signature doesn't match");
        }
        try {
            String orderId = JSON.readTree(rawBody).path("data").path("order").path("order_id").asText(null);
            if (orderId == null) {
                throw new InvalidWebhookException("Cashfree webhook without data.order.order_id");
            }
            return new PaymentWebhookEvent(orderId);
        } catch (JsonProcessingException e) {
            throw new InvalidWebhookException("Cashfree webhook body is not json");
        }
    }

    private byte[] hmacSha256(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(clientSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available", e);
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
        if ((phone == null || phone.isBlank()) && defaultPhone != null) {
            phone = defaultPhone;
        }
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

    // after this Cashfree marks the order EXPIRED and no payment can be started on it.
    private static String expiryTime(OffsetDateTime payBefore) {
        return payBefore == null ? null
                : payBefore.truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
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
                              @JsonProperty("order_tags") Map<String, String> orderTags,
                              @JsonProperty("order_meta") OrderMeta orderMeta,
                              @JsonProperty("order_expiry_time") String orderExpiryTime) {
    }

    record OrderMeta(@JsonProperty("notify_url") String notifyUrl) {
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
