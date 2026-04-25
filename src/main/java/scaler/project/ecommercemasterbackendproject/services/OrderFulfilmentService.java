package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.VendorOrderItemResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderItemNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.OrderItemStatus;

import java.util.List;
import java.util.UUID;

// the seller side of orders: each seller sees and ships only their own items
public interface OrderFulfilmentService {

    public List<VendorOrderItemResponseDTO> getMyItems(String vendorEmail, OrderItemStatus status);
    public VendorOrderItemResponseDTO markShipped(String vendorEmail, UUID itemId) throws OrderItemNotFoundException, InvalidOrderStateException;
    public VendorOrderItemResponseDTO markDelivered(String vendorEmail, UUID itemId) throws OrderItemNotFoundException, InvalidOrderStateException;

}
