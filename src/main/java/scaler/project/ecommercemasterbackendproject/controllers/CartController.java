package scaler.project.ecommercemasterbackendproject.controllers;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import scaler.project.ecommercemasterbackendproject.dtos.CartItemQuantityRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.CartItemRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.CartResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.CartItemNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidCartItemException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProductNotFoundException;
import scaler.project.ecommercemasterbackendproject.services.CartService;

import java.util.UUID;

@RestController()
@RequestMapping("/cart")
public class CartController {
    CartService cartService;

    CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartResponseDTO getCart(@AuthenticationPrincipal UserDetails userDetails) {
        return cartService.getCart(userDetails.getUsername());
    }

    @PostMapping("/items")
    public CartResponseDTO addItem(@Valid @RequestBody CartItemRequestDTO request,
                                   @AuthenticationPrincipal UserDetails userDetails)
            throws ProductNotFoundException, InvalidCartItemException {
        return cartService.addItem(userDetails.getUsername(), request.getProductId(), request.getQuantity());
    }

    @PutMapping("/items/{productId}")
    public CartResponseDTO updateQuantity(@PathVariable UUID productId,
                                          @Valid @RequestBody CartItemQuantityRequestDTO request,
                                          @AuthenticationPrincipal UserDetails userDetails)
            throws CartItemNotFoundException, InvalidCartItemException {
        return cartService.updateQuantity(userDetails.getUsername(), productId, request.getQuantity());
    }

    @DeleteMapping("/items/{productId}")
    public CartResponseDTO removeItem(@PathVariable UUID productId,
                                      @AuthenticationPrincipal UserDetails userDetails) {
        return cartService.removeItem(userDetails.getUsername(), productId);
    }

    @DeleteMapping
    public ResponseEntity<Void> clearCart(@AuthenticationPrincipal UserDetails userDetails) {
        cartService.clearCart(userDetails.getUsername());
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
