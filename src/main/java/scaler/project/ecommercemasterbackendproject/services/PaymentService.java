package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.PaymentResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.PaymentNotFoundException;
import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;

import java.util.List;
import java.util.UUID;

public interface PaymentService {

    public PaymentResponseDTO startPayment(String email, UUID orderId) throws OrderNotFoundException, InvalidOrderStateException, PaymentGatewayException;
    public PaymentResponseDTO verifyPayment(String email, UUID orderId, UUID paymentId) throws OrderNotFoundException, PaymentNotFoundException, PaymentGatewayException;
    public List<PaymentResponseDTO> getPayments(String email, UUID orderId) throws OrderNotFoundException;

}
