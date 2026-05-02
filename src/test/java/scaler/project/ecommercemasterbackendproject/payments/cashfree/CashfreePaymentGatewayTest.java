package scaler.project.ecommercemasterbackendproject.payments.cashfree;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentRequest;
import scaler.project.ecommercemasterbackendproject.payments.CreatePaymentResult;
import scaler.project.ecommercemasterbackendproject.payments.GatewayPaymentStatus;
import scaler.project.ecommercemasterbackendproject.payments.InvalidPaymentRequestException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentStatusResult;

import java.math.BigDecimal;
import java.util.UUID;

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
        gateway = new CashfreePaymentGateway(builder.build(), BASE, "test-app-id", "test-secret", "2025-01-01");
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

    private CreatePaymentRequest request(String phone) {
        return new CreatePaymentRequest(PAYMENT_ID, UUID.randomUUID(), new BigDecimal("499.50"), "INR",
                CUSTOMER_ID, "Riya Sharma", "riya@test.com", phone);
    }
}
