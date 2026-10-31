package scaler.project.ecommercemasterbackendproject.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import scaler.project.ecommercemasterbackendproject.configs.OpenApiConfig;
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
@Tag(name = "Seller orders")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class VendorOrderController {
    OrderFulfilmentService orderFulfilmentService;

    VendorOrderController(OrderFulfilmentService orderFulfilmentService) {
        this.orderFulfilmentService = orderFulfilmentService;
    }

    @Operation(summary = "List the order items I have to send, optionally by status")
    @GetMapping
    public List<VendorOrderItemResponseDTO> getMyItems(@RequestParam(required = false) OrderItemStatus status,
                                                       @AuthenticationPrincipal UserDetails userDetails) {
        return orderFulfilmentService.getMyItems(userDetails.getUsername(), status);
    }

    @Operation(summary = "Mark my item shipped", description = "Only for a PAID order. The customer gets an email.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "The order isn't paid, or the item isn't PENDING")
    @PatchMapping("/{itemId}/ship")
    public VendorOrderItemResponseDTO markShipped(@PathVariable UUID itemId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderItemNotFoundException, InvalidOrderStateException {
        return orderFulfilmentService.markShipped(userDetails.getUsername(), itemId);
    }

    @Operation(summary = "Mark my item delivered", description = "The order is COMPLETED once all its items are delivered.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "The item isn't SHIPPED")
    @PatchMapping("/{itemId}/deliver")
    public VendorOrderItemResponseDTO markDelivered(@PathVariable UUID itemId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderItemNotFoundException, InvalidOrderStateException {
        return orderFulfilmentService.markDelivered(userDetails.getUsername(), itemId);
    }
}
