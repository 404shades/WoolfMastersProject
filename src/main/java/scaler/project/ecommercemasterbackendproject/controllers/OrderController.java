package scaler.project.ecommercemasterbackendproject.controllers;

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
public class OrderController {
    OrderService orderService;

    OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    // places an order with everything in the cart, the body is optional
    @PostMapping
    public ResponseEntity<OrderResponseDTO> checkout(@Valid @RequestBody(required = false) CheckoutRequestDTO request,
                                                     @AuthenticationPrincipal UserDetails userDetails)
            throws CheckoutException {
        String address = request == null ? null : request.getShippingAddress();
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.checkout(userDetails.getUsername(), address));
    }

    @GetMapping
    public List<OrderResponseDTO> getMyOrders(@AuthenticationPrincipal UserDetails userDetails) {
        return orderService.getMyOrders(userDetails.getUsername());
    }

    @GetMapping("/{orderId}")
    public OrderResponseDTO getMyOrder(@PathVariable UUID orderId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException {
        return orderService.getMyOrder(userDetails.getUsername(), orderId);
    }

    @PostMapping("/{orderId}/cancel")
    public OrderResponseDTO cancelMyOrder(@PathVariable UUID orderId, @AuthenticationPrincipal UserDetails userDetails)
            throws OrderNotFoundException, InvalidOrderStateException {
        return orderService.cancelMyOrder(userDetails.getUsername(), orderId);
    }
}
