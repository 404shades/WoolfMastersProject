package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.PaymentResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.PublicCheckoutDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.PaymentNotFoundException;
import org.springframework.http.HttpHeaders;
import scaler.project.ecommercemasterbackendproject.payments.InvalidWebhookException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

public interface PaymentService {

    public PaymentResponseDTO startPayment(String email, UUID orderId) throws OrderNotFoundException, InvalidOrderStateException, PaymentGatewayException;
    public PaymentResponseDTO verifyPayment(String email, UUID orderId, UUID paymentId) throws OrderNotFoundException, PaymentNotFoundException, PaymentGatewayException;
    public List<PaymentResponseDTO> getPayments(String email, UUID orderId) throws OrderNotFoundException;
    public void handleWebhook(String provider, HttpHeaders headers, String rawBody) throws InvalidWebhookException, PaymentGatewayException;
    public void refreshPayment(UUID paymentId) throws PaymentGatewayException;
    public List<UUID> findUnfinishedPayments(Duration olderThan, Duration notOlderThan);
    public PublicCheckoutDTO getCheckout(UUID paymentId) throws PaymentNotFoundException, PaymentGatewayException;
    public PublicCheckoutDTO refreshCheckout(UUID paymentId) throws PaymentNotFoundException, PaymentGatewayException;

}
