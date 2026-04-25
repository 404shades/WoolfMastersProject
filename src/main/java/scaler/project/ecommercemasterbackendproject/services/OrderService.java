package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.CheckoutException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;

import java.util.List;
import java.util.UUID;

public interface OrderService {

    public OrderResponseDTO checkout(String email, String shippingAddress) throws CheckoutException;
    public List<OrderResponseDTO> getMyOrders(String email);
    public OrderResponseDTO getMyOrder(String email, UUID orderId) throws OrderNotFoundException;
    public OrderResponseDTO cancelMyOrder(String email, UUID orderId) throws OrderNotFoundException, InvalidOrderStateException;
    public List<OrderResponseDTO> getAllOrders(OrderStatus status);

}
