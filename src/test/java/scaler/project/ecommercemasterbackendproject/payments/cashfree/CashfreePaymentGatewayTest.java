package scaler.project.ecommercemasterbackendproject.payments.cashfree;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentRequest;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentResult;
import scaler.project.ecommercemasterbackendproject.payments.GatewayPaymentStatus;
import scaler.project.ecommercemasterbackendproject.payments.InvalidPaymentRequestException;
import scaler.project.ecommercemasterbackendproject.payments.InvalidWebhookException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentStatusResult;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

// a fake Cashfree server: checks what we send and how we read Cashfree's answers
class CashfreePaymentGatewayTest {

    private static final String BASE = "https://sandbox.cashfree.com/pg";
    private static final UUID PAYMENT_ID = UUID.fromString("3f1c2a9e-0b7d-4e5a-9c1f-2d6e8a4b7c10");
    private static final UUID CUSTOMER_ID = UUID.fromString("aa11bb22-cc33-dd44-ee55-ff6677889900");

    private MockRestServiceServer server;
    private CashfreePaymentGateway gateway;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        gateway = new CashfreePaymentGateway(builder.build(), BASE, "test-app-id", "test-secret", "2025-01-01", "", "");
    }

    @Test
    void checkoutDataGetsTheSessionFromCashfreeAgain() throws Exception {
        server.expect(requestTo(BASE + "/orders/" + PAYMENT_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"cf_order_id": 2149460581, "order_id": "%s", "order_status": "ACTIVE",
                         "payment_session_id": "session_again_456"}
                        """.formatted(PAYMENT_ID), MediaType.APPLICATION_JSON));

        Map<String, String> data = gateway.checkoutData(PAYMENT_ID.toString(), new BigDecimal("499.50"), "INR");

        assertEquals("session_again_456", data.get("paymentSessionId"));
        assertEquals("2149460581", data.get("cfOrderId"));
        assertEquals("sandbox", data.get("environment"));
        server.verify();
    }

    @Test
    void createOrderSendsOurIdsAndReturnsTheSession() throws Exception {
        server.expect(requestTo(BASE + "/orders"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-client-id", "test-app-id"))
                .andExpect(header("x-client-secret", "test-secret"))
                .andExpect(header("x-api-version", "2025-01-01"))
                .andExpect(header("x-idempotency-key", PAYMENT_ID.toString()))
                .andExpect(jsonPath("$.order_id").value(PAYMENT_ID.toString()))
                .andExpect(jsonPath("$.order_amount").value(499.5))
                .andExpect(jsonPath("$.order_currency").value("INR"))
                .andExpect(jsonPath("$.customer_details.customer_id").value("aa11bb22cc33dd44ee55ff6677889900"))
                .andExpect(jsonPath("$.customer_details.customer_phone").value("9876543210"))
                .andExpect(jsonPath("$.customer_details.customer_email").value("riya@test.com"))
                // the payment page closes when our time to pay ends, whole seconds with the offset
                .andExpect(jsonPath("$.order_expiry_time").value("2026-12-01T10:40:00+05:30"))
                .andRespond(withSuccess("""
                        {"cf_order_id": "2149460581", "order_id": "%s", "order_status": "ACTIVE",
                         "payment_session_id": "session_abc123", "entity": "order"}
                        """.formatted(PAYMENT_ID), MediaType.APPLICATION_JSON));

        CreatePaymentResult result = gateway.createPayment(request("98765 43210"));

        assertEquals(PAYMENT_ID.toString(), result.providerOrderId());
        assertEquals("session_abc123", result.checkoutData().get("paymentSessionId"));
        assertEquals("sandbox", result.checkoutData().get("environment"));
        server.verify();
    }

    @Test
    void phoneIsRequiredAndCheckedBeforeCallingCashfree() {
        InvalidPaymentRequestException missing = assertThrows(InvalidPaymentRequestException.class,
                () -> gateway.createPayment(request(null)));
        assertTrue(missing.getMessage().contains("phone"));
        assertThrows(InvalidPaymentRequestException.class, () -> gateway.createPayment(request("12345")));
        // nothing was sent to Cashfree
        server.verify();
    }

    @Test
    void customerWithoutPhoneGetsTheDefaultOne() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer otherServer = MockRestServiceServer.bindTo(builder).build();
        CashfreePaymentGateway withDefault = new CashfreePaymentGateway(builder.build(), BASE, "id", "secret", "2025-01-01",
                "", "9999999999");
        otherServer.expect(requestTo(BASE + "/orders"))
                .andExpect(jsonPath("$.customer_details.customer_phone").value("9999999999"))
                .andRespond(withSuccess("{\"order_id\":\"x\",\"payment_session_id\":\"s\",\"order_status\":\"ACTIVE\"}", MediaType.APPLICATION_JSON));
        withDefault.createPayment(request(null));
        otherServer.verify();
    }

    @Test
    void countryCodePhoneIsAccepted() throws Exception {
        server.expect(requestTo(BASE + "/orders"))
                .andExpect(jsonPath("$.customer_details.customer_phone").value("+919876543210"))
                .andRespond(withSuccess("{\"order_id\":\"x\",\"payment_session_id\":\"s\",\"order_status\":\"ACTIVE\"}", MediaType.APPLICATION_JSON));
        gateway.createPayment(request("+91 98765-43210"));
        server.verify();
    }

    @Test
    void activeOrderIsStillPending() throws Exception {
        server.expect(requestTo(BASE + "/orders/" + PAYMENT_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"order_id\":\"" + PAYMENT_ID + "\",\"order_status\":\"ACTIVE\"}", MediaType.APPLICATION_JSON));

        assertEquals(GatewayPaymentStatus.PENDING, gateway.fetchStatus(PAYMENT_ID.toString()).status());
    }

    @Test
    void paidOrderReportsTheSuccessfulAttempt() throws Exception {
        server.expect(requestTo(BASE + "/orders/" + PAYMENT_ID))
                .andRespond(withSuccess("{\"order_id\":\"" + PAYMENT_ID + "\",\"order_status\":\"PAID\"}", MediaType.APPLICATION_JSON));
        // a failed card first, then a successful UPI payment in the same checkout
        server.expect(requestTo(BASE + "/orders/" + PAYMENT_ID + "/payments"))
                .andRespond(withSuccess("""
                        [{"cf_payment_id": "111", "payment_status": "FAILED", "payment_amount": 499.50},
                         {"cf_payment_id": 222, "payment_status": "SUCCESS", "payment_amount": 499.50}]
                        """, MediaType.APPLICATION_JSON));

        PaymentStatusResult result = gateway.fetchStatus(PAYMENT_ID.toString());
        assertEquals(GatewayPaymentStatus.PAID, result.status());
        assertEquals("222", result.providerPaymentId());
        assertEquals(0, new BigDecimal("499.50").compareTo(result.amountPaid()));
    }

    @Test
    void expiredOrTerminatedOrderFails() throws Exception {
        server.expect(requestTo(BASE + "/orders/a"))
                .andRespond(withSuccess("{\"order_id\":\"a\",\"order_status\":\"EXPIRED\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/orders/b"))
                .andRespond(withSuccess("{\"order_id\":\"b\",\"order_status\":\"TERMINATED\"}", MediaType.APPLICATION_JSON));

        assertEquals(GatewayPaymentStatus.FAILED, gateway.fetchStatus("a").status());
        assertEquals(GatewayPaymentStatus.FAILED, gateway.fetchStatus("b").status());
    }

    @Test
    void wrongKeysAreOurProblemNotTheCustomers() {
        server.expect(requestTo(BASE + "/orders"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"authentication Failed\",\"code\":\"request_failed\",\"type\":\"authentication_error\"}"));

        PaymentGatewayException e = assertThrows(PaymentGatewayException.class, () -> gateway.createPayment(request("9876543210")));
        assertFalse(e instanceof InvalidPaymentRequestException);
    }

    @Test
    void invalidRequestIsShownToTheCustomer() {
        server.expect(requestTo(BASE + "/orders"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"order_amount : must be greater than or equal to 1\",\"code\":\"order_amount_invalid\",\"type\":\"invalid_request_error\"}"));

        InvalidPaymentRequestException e = assertThrows(InvalidPaymentRequestException.class,
                () -> gateway.createPayment(request("9876543210")));
        assertTrue(e.getMessage().contains("order_amount"));
    }

    @Test
    void notifyUrlIsSentWhenConfigured() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer otherServer = MockRestServiceServer.bindTo(builder).build();
        CashfreePaymentGateway withWebhooks = new CashfreePaymentGateway(builder.build(), BASE, "id", "secret", "2025-01-01",
                "https://shop.example.com/payments/webhooks/cashfree", "");
        otherServer.expect(requestTo(BASE + "/orders"))
                .andExpect(jsonPath("$.order_meta.notify_url").value("https://shop.example.com/payments/webhooks/cashfree"))
                .andRespond(withSuccess("{\"order_id\":\"x\",\"payment_session_id\":\"s\",\"order_status\":\"ACTIVE\"}", MediaType.APPLICATION_JSON));
        withWebhooks.createPayment(request("9876543210"));
        otherServer.verify();
    }

    // signature built exactly as Cashfree documents it: base64(HMAC-SHA256(timestamp + body, secret key))
    @Test
    void webhookWithCashfreeSignatureIsAccepted() throws Exception {
        String body = "{\"data\":{\"order\":{\"order_id\":\"" + PAYMENT_ID + "\",\"order_amount\":499.5},"
                + "\"payment\":{\"payment_status\":\"SUCCESS\"}},\"type\":\"PAYMENT_SUCCESS_WEBHOOK\"}";
        String timestamp = "1795946200000";

        assertEquals(PAYMENT_ID.toString(), gateway.parseWebhook(webhookHeaders(timestamp, sign(timestamp + body, "test-secret")), body).providerOrderId());
    }

    @Test
    void webhookWithWrongSignatureOrChangedBodyIsRejected() {
        String body = "{\"data\":{\"order\":{\"order_id\":\"" + PAYMENT_ID + "\"}}}";
        String timestamp = "1795946200000";
        String goodSignature = sign(timestamp + body, "test-secret");

        // someone who doesn't know our secret key
        assertThrows(InvalidWebhookException.class,
                () -> gateway.parseWebhook(webhookHeaders(timestamp, sign(timestamp + body, "guessed-secret")), body));
        // a real signature, but the body was changed (explan: a different order id)
        assertThrows(InvalidWebhookException.class,
                () -> gateway.parseWebhook(webhookHeaders(timestamp, goodSignature), body.replace(PAYMENT_ID.toString(), UUID.randomUUID().toString())));
        // the timestamp is part of what is signed
        assertThrows(InvalidWebhookException.class,
                () -> gateway.parseWebhook(webhookHeaders("1795946299999", goodSignature), body));
        // no signature at all
        assertThrows(InvalidWebhookException.class, () -> gateway.parseWebhook(new HttpHeaders(), body));
    }

    private HttpHeaders webhookHeaders(String timestamp, String signature) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("x-webhook-timestamp", timestamp);
        headers.add("x-webhook-signature", signature);
        return headers;
    }

    private String sign(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private CreatePaymentRequest request(String phone) {
        return new CreatePaymentRequest(PAYMENT_ID, UUID.randomUUID(), new BigDecimal("499.50"), "INR",
                CUSTOMER_ID, "Riya Sharma", "riya@test.com", phone,
                OffsetDateTime.parse("2026-12-01T10:40:00.123+05:30"));
    }
}
