package scaler.project.ecommercemasterbackendproject.controllers;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.dtos.VendorOrderItemResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderItemNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.OrderItemStatus;
import scaler.project.ecommercemasterbackendproject.services.OrderFulfilmentService;

import java.util.List;
import java.util.UUID;

@RestController()
@RequestMapping("/vendor/order-items")
public class VendorOrderController {
    OrderFulfilmentService orderFulfilmentService;

    VendorOrderController(OrderFulfilmentService orderFulfilmentService) {
        this.orderFulfilmentService = orderFulfilmentService;
    }

    @GetMapping
    public List<VendorOrderItemResponseDTO> getMyItems(@RequestParam(required = false) OrderItemStatus status,
                                                       @AuthenticationPrincipal UserDetails userDetails) {
        return orderFulfilmentService.getMyItems(userDetails.getUsername(), status);
    }

    @PatchMapping("/{itemId}/ship")
    public VendorOrderItemResponseDTO markShipped(@PathVariable UUID itemId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderItemNotFoundException, InvalidOrderStateException {
        return orderFulfilmentService.markShipped(userDetails.getUsername(), itemId);
    }

    @PatchMapping("/{itemId}/deliver")
    public VendorOrderItemResponseDTO markDelivered(@PathVariable UUID itemId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderItemNotFoundException, InvalidOrderStateException {
        return orderFulfilmentService.markDelivered(userDetails.getUsername(), itemId);
    }
}
