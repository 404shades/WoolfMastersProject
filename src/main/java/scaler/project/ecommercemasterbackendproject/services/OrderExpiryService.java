package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.payments.PaymentGatewayException;

import java.util.List;
import java.util.UUID;

public interface OrderExpiryService {
    public List<UUID> findOrdersPastPayBy();
    public boolean expireIfUnpaid(UUID orderId) throws PaymentGatewayException;
}
