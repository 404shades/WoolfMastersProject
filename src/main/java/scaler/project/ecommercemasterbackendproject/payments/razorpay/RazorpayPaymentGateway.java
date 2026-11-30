package scaler.project.ecommercemasterbackendproject.payments.razorpay;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

// Razorpay Implementation.
@Component
public class RazorpayPaymentGateway implements PaymentGateway {
    private static final Logger log = LoggerFactory.getLogger(RazorpayPaymentGateway.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestClient restClient;
    private final String keyId;
    private final String webhookSecret;

    @Autowired
    public RazorpayPaymentGateway(RestClient.Builder builder,
                                  @Value("${razorpay.base-url}") String baseUrl,
                                  @Value("${razorpay.key-id}") String keyId,
                                  @Value("${razorpay.key-secret}") String keySecret,
                                  @Value("${razorpay.webhook-secret}") String webhookSecret) {
        this(builder.requestFactory(timeouts()).build(), baseUrl, keyId, keySecret, webhookSecret);
    }

    // used by the tests with a fake Razorpay server
    RazorpayPaymentGateway(RestClient restClient, String baseUrl, String keyId, String keySecret, String webhookSecret) {
        this.restClient = restClient.mutate()
                .baseUrl(baseUrl)
                // every Razorpay api call uses basic auth with key id and key secret
                .defaultHeaders(headers -> headers.setBasicAuth(keyId, keySecret))
                .build();
        this.keyId = keyId;
        this.webhookSecret = webhookSecret;
    }

    @Override
    public String name() {
        return "RAZORPAY";
    }

    // Razorpay makes its own order id, that becomes our providerOrderId.
    // Our payment id goes in "receipt", which Razorpay keeps unique, so the same payment can't
    // create two Razorpay orders. The key id is public, the frontend's checkout needs it.
    @Override
    public CreatePaymentResult createPayment(CreatePaymentRequest request) throws PaymentGatewayException {
        long amountInPaise = toPaise(request.amount());
        CreateOrderRequest body = new CreateOrderRequest(amountInPaise, request.currency(), request.paymentId().toString(),
                Map.of("paymentId", request.paymentId().toString(), "orderId", request.orderId().toString()));
        try {
            RazorpayOrder order = restClient.post()
                    .uri("/orders")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(RazorpayOrder.class);
            if (order == null || order.id() == null) {
                throw new PaymentGatewayException("Razorpay create order returned no id");
            }
            return new CreatePaymentResult(order.id(), Map.of(
                    "keyId", keyId,
                    "razorpayOrderId", order.id(),
                    "amount", String.valueOf(amountInPaise),
                    "currency", request.currency()));
        } catch (RestClientResponseException e) {
            throw translate("create order", e);
        } catch (RestClientException e) {
            throw new PaymentGatewayException("Could not reach Razorpay to create order", e);
        }
    }

    // everything Razorpay's checkout needs is ours already: the public key id and its order id
    @Override
    public Map<String, String> checkoutData(String providerOrderId, BigDecimal amount, String currency) {
        return Map.of(
                "keyId", keyId,
                "razorpayOrderId", providerOrderId,
                "amount", String.valueOf(toPaise(amount)),
                "currency", currency);
    }

    // The ORDER decides: "paid" only after a payment was captured, "created" is
    // still pending. "attempted" can mean a failed try (the customer can try again) or a payment
    // that is authorized but not captured yet.
    @Override
    public PaymentStatusResult fetchStatus(String providerOrderId) throws PaymentGatewayException {
        try {
            RazorpayOrder order = restClient.get()
                    .uri("/orders/{orderId}", providerOrderId)
                    .retrieve()
                    .body(RazorpayOrder.class);
            if (order == null) {
                throw new PaymentGatewayException("Razorpay fetch order returned nothing for " + providerOrderId);
            }
            if ("paid".equals(order.status())) {
                return paidResult(providerOrderId);
            }
            if ("attempted".equals(order.status())) {
                return captureIfAuthorized(order);
            }
            return new PaymentStatusResult(GatewayPaymentStatus.PENDING, null, null, null);
        } catch (RestClientResponseException e) {
            throw translate("fetch order", e);
        } catch (RestClientException e) {
            throw new PaymentGatewayException("Could not reach Razorpay to fetch order", e);
        }
    }

    // Authorized means the bank has blocked the money, but Razorpay only moves it to us after a
    // capture, and refunds it to the customer if nobody captures it within 3 days. 
    private PaymentStatusResult captureIfAuthorized(RazorpayOrder order) {
        PaymentList payments = paymentsOf(order.id());
        RazorpayPayment authorized = payments.items().stream()
                .filter(payment -> "authorized".equals(payment.status()) && payment.amount() == order.amount())
                .findFirst()
                .orElse(null);
        if (authorized == null) {
            return new PaymentStatusResult(GatewayPaymentStatus.PENDING, null, null, null);
        }
        try {
            RazorpayPayment captured = restClient.post()
                    .uri("/payments/{paymentId}/capture", authorized.id())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", authorized.amount(), "currency", order.currency()))
                    .retrieve()
                    .body(RazorpayPayment.class);
            if (captured != null && "captured".equals(captured.status())) {
                log.info("Captured Razorpay payment {} for order {}", captured.id(), order.id());
                return new PaymentStatusResult(GatewayPaymentStatus.PAID, captured.id(), fromPaise(captured.amount()), null);
            }
        } catch (RestClientResponseException e) {
            // expl: captured in between by auto capture or another of our calls. ask again below
            log.info("Razorpay capture of {} answered {}, checking the order again", authorized.id(), e.getStatusCode());
        }
        return paidResult(order.id());
    }

    private PaymentList paymentsOf(String providerOrderId) {
        PaymentList payments = restClient.get()
                .uri("/orders/{orderId}/payments", providerOrderId)
                .retrieve()
                .body(PaymentList.class);
        return payments == null || payments.items() == null ? new PaymentList(List.of()) : payments;
    }

    private PaymentStatusResult paidResult(String providerOrderId) {
        return paymentsOf(providerOrderId).items().stream()
                .filter(payment -> "captured".equals(payment.status()))
                .findFirst()
                .map(payment -> new PaymentStatusResult(GatewayPaymentStatus.PAID, payment.id(), fromPaise(payment.amount()), null))
                .orElse(new PaymentStatusResult(GatewayPaymentStatus.PENDING, null, null, null));
    }

    // Razorpay signs webhooks with the webhook secret set in its dashboard settings.
    // hex code in X-Razorpay-Signature.
    // Payment events carry the order id in its payloadd
    @Override
    public PaymentWebhookEvent parseWebhook(HttpHeaders headers, String rawBody) throws InvalidWebhookException {
        String signature = headers.getFirst("X-Razorpay-Signature");
        if (signature == null || rawBody == null) {
            throw new InvalidWebhookException("Razorpay webhook without signature");
        }
        String expected = HexFormat.of().formatHex(hmacSha256(rawBody, webhookSecret));
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidWebhookException("Razorpay webhook signature doesn't match");
        }
        try {
            JsonNode payload = JSON.readTree(rawBody).path("payload");
            String orderId = payload.path("payment").path("entity").path("order_id").asText(null);
            if (orderId == null) {
                orderId = payload.path("order").path("entity").path("id").asText(null);
            }
            if (orderId == null) {
                throw new InvalidWebhookException("Razorpay webhook without an order id");
            }
            return new PaymentWebhookEvent(orderId);
        } catch (JsonProcessingException e) {
            throw new InvalidWebhookException("Razorpay webhook body is not json");
        }
    }

    // amounts go to Razorpay in the smallest unit: 2499.00 rupees -> 249900 paise
    static long toPaise(BigDecimal amount) {
        return amount.movePointRight(2).longValueExact();
    }

    static BigDecimal fromPaise(long paise) {
        return BigDecimal.valueOf(paise, 2);
    }

    private static byte[] hmacSha256(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is not available", e);
        }
    }

    // Razorpay answers 400 for both bad requests and bad keys, so the error code decides:
    // BAD_REQUEST_ERROR about the payment itself is shown to the customer, a key problem is ours
    private PaymentGatewayException translate(String action, RestClientResponseException e) {
        JsonNode error = errorBody(e);
        String description = error.path("description").asText("");
        log.warn("Razorpay {} failed with {}: {} {}", action, e.getStatusCode(), error.path("code").asText(""), description);
        boolean authProblem = e.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()
                || description.toLowerCase().contains("authentication");
        if (e.getStatusCode().value() == HttpStatus.BAD_REQUEST.value() && !authProblem) {
            return new InvalidPaymentRequestException("Payment provider refused the payment: " + description);
        }
        return new PaymentGatewayException("Razorpay " + action + " failed with " + e.getStatusCode());
    }

    private JsonNode errorBody(RestClientResponseException e) {
        try {
            return JSON.readTree(e.getResponseBodyAsString()).path("error");
        } catch (JsonProcessingException | RuntimeException parseError) {
            return JSON.createObjectNode();
        }
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));
        return factory;
    }

    // only the fields we use from razorpay
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record CreateOrderRequest(@JsonProperty("amount") long amount,
                              @JsonProperty("currency") String currency,
                              @JsonProperty("receipt") String receipt,
                              @JsonProperty("notes") Map<String, String> notes) {
    }

    record RazorpayOrder(@JsonProperty("id") String id,
                         @JsonProperty("status") String status,
                         @JsonProperty("amount") long amount,
                         @JsonProperty("currency") String currency) {
    }

    record PaymentList(@JsonProperty("items") List<RazorpayPayment> items) {
    }

    record RazorpayPayment(@JsonProperty("id") String id,
                           @JsonProperty("status") String status,
                           @JsonProperty("amount") long amount) {
    }
}
