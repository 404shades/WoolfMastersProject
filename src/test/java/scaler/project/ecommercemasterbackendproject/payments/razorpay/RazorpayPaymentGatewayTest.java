package scaler.project.ecommercemasterbackendproject.payments.razorpay;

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
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

// a fake Razorpay server: checks what we send and how we read Razorpay's answers
class RazorpayPaymentGatewayTest {

    private static final String BASE = "https://api.razorpay.com/v1";
    private static final UUID PAYMENT_ID = UUID.fromString("3f1c2a9e-0b7d-4e5a-9c1f-2d6e8a4b7c10");

    private MockRestServiceServer server;
    private RazorpayPaymentGateway gateway;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        gateway = new RazorpayPaymentGateway(builder.build(), BASE, "rzp_test_key", "key-secret", "webhook-secret");
    }

    @Test
    void checkoutDataIsBuiltWithoutCallingRazorpayAndHasNoSecret() {
        Map<String, String> data = gateway.checkoutData("order_live_1", new BigDecimal("1499.50"), "INR");

        assertEquals("rzp_test_key", data.get("keyId"));
        assertEquals("order_live_1", data.get("razorpayOrderId"));
        assertEquals("149950", data.get("amount"));
        assertEquals("INR", data.get("currency"));
        assertFalse(data.containsValue("key-secret"), "the secret key must never reach a browser");
        server.verify();
    }

    @Test
    void createOrderSendsPaiseAndOurPaymentIdAsReceipt() throws Exception {
        String basic = "Basic " + Base64.getEncoder().encodeToString("rzp_test_key:key-secret".getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo(BASE + "/orders"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", basic))
                .andExpect(jsonPath("$.amount").value(249950))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.receipt").value(PAYMENT_ID.toString()))
                .andExpect(jsonPath("$.notes.paymentId").value(PAYMENT_ID.toString()))
                .andRespond(withSuccess("""
                        {"id": "order_RB58MiP5SPFYyM", "entity": "order", "amount": 249950, "currency": "INR",
                         "receipt": "%s", "status": "created", "attempts": 0}
                        """.formatted(PAYMENT_ID), MediaType.APPLICATION_JSON));

        CreatePaymentResult result = gateway.createPayment(request(new BigDecimal("2499.50"), null));

        assertEquals("order_RB58MiP5SPFYyM", result.providerOrderId());
        assertEquals("rzp_test_key", result.checkoutData().get("keyId"));
        assertEquals("249950", result.checkoutData().get("amount"));
        server.verify();
    }

    @Test
    void noPhoneNumberNeeded() throws Exception {
        server.expect(requestTo(BASE + "/orders"))
                .andRespond(withSuccess("{\"id\":\"order_x\",\"status\":\"created\",\"amount\":100}", MediaType.APPLICATION_JSON));
        assertEquals("order_x", gateway.createPayment(request(new BigDecimal("1.00"), null)).providerOrderId());
    }

    @Test
    void createdOrderAndFailedAttemptArePending() throws Exception {
        server.expect(requestTo(BASE + "/orders/order_a"))
                .andRespond(withSuccess("{\"id\":\"order_a\",\"status\":\"created\",\"amount\":100,\"currency\":\"INR\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/orders/order_b"))
                .andRespond(withSuccess("{\"id\":\"order_b\",\"status\":\"attempted\",\"amount\":100,\"currency\":\"INR\"}", MediaType.APPLICATION_JSON));
        // the only try failed, the customer can still try again
        server.expect(requestTo(BASE + "/orders/order_b/payments"))
                .andRespond(withSuccess("{\"items\":[{\"id\":\"pay_f\",\"status\":\"failed\",\"amount\":100}]}", MediaType.APPLICATION_JSON));

        assertEquals(GatewayPaymentStatus.PENDING, gateway.fetchStatus("order_a").status());
        assertEquals(GatewayPaymentStatus.PENDING, gateway.fetchStatus("order_b").status());
        server.verify();
    }

    @Test
    void authorizedPaymentOfTheOrderAmountIsCaptured() throws Exception {
        server.expect(requestTo(BASE + "/orders/order_c"))
                .andRespond(withSuccess("{\"id\":\"order_c\",\"status\":\"attempted\",\"amount\":189950,\"currency\":\"INR\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/orders/order_c/payments"))
                .andRespond(withSuccess("{\"items\":[{\"id\":\"pay_auth\",\"status\":\"authorized\",\"amount\":189950}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/payments/pay_auth/capture"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.amount").value(189950))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andRespond(withSuccess("{\"id\":\"pay_auth\",\"status\":\"captured\",\"amount\":189950}", MediaType.APPLICATION_JSON));

        PaymentStatusResult result = gateway.fetchStatus("order_c");
        assertEquals(GatewayPaymentStatus.PAID, result.status());
        assertEquals("pay_auth", result.providerPaymentId());
        assertEquals(new BigDecimal("1899.50"), result.amountPaid());
        server.verify();
    }

    @Test
    void authorizedPaymentOfAnotherAmountIsNotCaptured() throws Exception {
        server.expect(requestTo(BASE + "/orders/order_d"))
                .andRespond(withSuccess("{\"id\":\"order_d\",\"status\":\"attempted\",\"amount\":189950,\"currency\":\"INR\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/orders/order_d/payments"))
                .andRespond(withSuccess("{\"items\":[{\"id\":\"pay_odd\",\"status\":\"authorized\",\"amount\":100}]}", MediaType.APPLICATION_JSON));
        // no capture call is expected, the fake server would fail the test on one

        assertEquals(GatewayPaymentStatus.PENDING, gateway.fetchStatus("order_d").status());
        server.verify();
    }

    @Test
    void captureRaceIsResolvedByAskingAgain() throws Exception {
        server.expect(requestTo(BASE + "/orders/order_e"))
                .andRespond(withSuccess("{\"id\":\"order_e\",\"status\":\"attempted\",\"amount\":500,\"currency\":\"INR\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/orders/order_e/payments"))
                .andRespond(withSuccess("{\"items\":[{\"id\":\"pay_r\",\"status\":\"authorized\",\"amount\":500}]}", MediaType.APPLICATION_JSON));
        // auto capture got there first
        server.expect(requestTo(BASE + "/payments/pay_r/capture"))
                .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"BAD_REQUEST_ERROR\",\"description\":\"This payment has already been captured\"}}"));
        server.expect(requestTo(BASE + "/orders/order_e/payments"))
                .andRespond(withSuccess("{\"items\":[{\"id\":\"pay_r\",\"status\":\"captured\",\"amount\":500}]}", MediaType.APPLICATION_JSON));

        PaymentStatusResult result = gateway.fetchStatus("order_e");
        assertEquals(GatewayPaymentStatus.PAID, result.status());
        assertEquals("pay_r", result.providerPaymentId());
        server.verify();
    }

    @Test
    void paidOrderReportsTheCapturedPaymentInRupees() throws Exception {
        server.expect(requestTo(BASE + "/orders/order_p"))
                .andRespond(withSuccess("{\"id\":\"order_p\",\"status\":\"paid\",\"amount\":249950}", MediaType.APPLICATION_JSON));
        // a failed UPI try first, then a captured card payment
        server.expect(requestTo(BASE + "/orders/order_p/payments"))
                .andRespond(withSuccess("""
                        {"entity": "collection", "count": 2, "items": [
                          {"id": "pay_failed1", "status": "failed", "amount": 249950},
                          {"id": "pay_ok2", "status": "captured", "amount": 249950}]}
                        """, MediaType.APPLICATION_JSON));

        PaymentStatusResult result = gateway.fetchStatus("order_p");
        assertEquals(GatewayPaymentStatus.PAID, result.status());
        assertEquals("pay_ok2", result.providerPaymentId());
        assertEquals(new BigDecimal("2499.50"), result.amountPaid());
    }

    @Test
    void webhookSignedWithTheWebhookSecretIsAccepted() throws Exception {
        String body = """
                {"entity":"event","event":"payment.captured","contains":["payment"],
                 "payload":{"payment":{"entity":{"id":"pay_ok2","order_id":"order_RB58MiP5SPFYyM","status":"captured"}}}}""";
        assertEquals("order_RB58MiP5SPFYyM", gateway.parseWebhook(headers(hexHmac(body, "webhook-secret")), body).providerOrderId());

        String orderPaid = "{\"event\":\"order.paid\",\"payload\":{\"order\":{\"entity\":{\"id\":\"order_Q\"}}}}";
        assertEquals("order_Q", gateway.parseWebhook(headers(hexHmac(orderPaid, "webhook-secret")), orderPaid).providerOrderId());
    }

    @Test
    void webhookWithWrongSecretOrChangedBodyIsRejected() {
        String body = "{\"payload\":{\"payment\":{\"entity\":{\"order_id\":\"order_A\"}}}}";
        // the api key secret is not the webhook secret
        assertThrows(InvalidWebhookException.class, () -> gateway.parseWebhook(headers(hexHmac(body, "key-secret")), body));
        assertThrows(InvalidWebhookException.class,
                () -> gateway.parseWebhook(headers(hexHmac(body, "webhook-secret")), body.replace("order_A", "order_B")));
        assertThrows(InvalidWebhookException.class, () -> gateway.parseWebhook(new HttpHeaders(), body));
    }

    @Test
    void validationErrorIsShownButKeyErrorIsNot() {
        server.expect(requestTo(BASE + "/orders"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"BAD_REQUEST_ERROR\",\"description\":\"The amount must be atleast INR 1.00\",\"field\":\"amount\"}}"));
        server.expect(requestTo(BASE + "/orders"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"BAD_REQUEST_ERROR\",\"description\":\"Authentication failed\"}}"));

        InvalidPaymentRequestException shown = assertThrows(InvalidPaymentRequestException.class,
                () -> gateway.createPayment(request(new BigDecimal("0.50"), null)));
        assertTrue(shown.getMessage().contains("INR 1.00"));

        PaymentGatewayException hidden = assertThrows(PaymentGatewayException.class,
                () -> gateway.createPayment(request(new BigDecimal("10.00"), null)));
        assertFalse(hidden instanceof InvalidPaymentRequestException);
    }

    @Test
    void paiseConversionIsExact() {
        assertEquals(249950, RazorpayPaymentGateway.toPaise(new BigDecimal("2499.50")));
        assertEquals(new BigDecimal("0.10"), RazorpayPaymentGateway.fromPaise(10));
    }

    private HttpHeaders headers(String signature) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Razorpay-Signature", signature);
        return headers;
    }

    private String hexHmac(String body, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private CreatePaymentRequest request(BigDecimal amount, String phone) {
        return new CreatePaymentRequest(PAYMENT_ID, UUID.randomUUID(), amount, "INR",
                UUID.randomUUID(), "Riya Sharma", "riya@test.com", phone, null);
    }
}
