package scaler.project.ecommercemasterbackendproject.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import scaler.project.ecommercemasterbackendproject.configs.OpenApiConfig;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.dtos.CheckoutRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.CheckoutException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderNotFoundException;
import scaler.project.ecommercemasterbackendproject.services.OrderService;

import java.util.List;
import java.util.UUID;

// the customer's own orders, always found from the token
@RestController()
@RequestMapping("/orders")
@Tag(name = "Orders")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class OrderController {
    OrderService orderService;

    OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    // places an order with everything in the cart, the body is optional
    @Operation(summary = "Place an order from my cart", description = "Reserves the stock, copies today's prices into the order and empties the cart. The order then has to be paid within 30 minutes, after that it expires and the stock is released. Without a shippingAddress the default address of the customer profile is used.")
    @ApiResponse(responseCode = "201", description = "Order placed, waiting for payment", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "errorCode: cart_empty, item_unavailable, out_of_stock or address_required")
    @PostMapping
    public ResponseEntity<OrderResponseDTO> checkout(@Valid @RequestBody(required = false) CheckoutRequestDTO request,
                                                     @AuthenticationPrincipal UserDetails userDetails)
            throws CheckoutException {
        String address = request == null ? null : request.getShippingAddress();
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.checkout(userDetails.getUsername(), address));
    }

    @Operation(summary = "List my orders, newest first")
    @GetMapping
    public List<OrderResponseDTO> getMyOrders(@AuthenticationPrincipal UserDetails userDetails) {
        return orderService.getMyOrders(userDetails.getUsername());
    }

    @Operation(summary = "See one of my orders")
    @GetMapping("/{orderId}")
    public OrderResponseDTO getMyOrder(@PathVariable UUID orderId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException {
        return orderService.getMyOrder(userDetails.getUsername(), orderId);
    }

    @Operation(summary = "Cancel my order", description = "Only an unpaid (PLACED) order where nothing is shipped yet. The stock goes back on sale.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "The order isn't PLACED any more, or part of it is shipped")
    @PostMapping("/{orderId}/cancel")
    public OrderResponseDTO cancelMyOrder(@PathVariable UUID orderId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException, InvalidOrderStateException {
        return orderService.cancelMyOrder(userDetails.getUsername(), orderId);
    }
}
