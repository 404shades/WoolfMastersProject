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
@Tag(name = "Cart")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
public class CartController {
    CartService cartService;

    CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @Operation(summary = "See my cart", description = "Each item says if it can still be bought (`available`), prices are today's prices.")
    @GetMapping
    public CartResponseDTO getCart(@AuthenticationPrincipal UserDetails userDetails) {
        return cartService.getCart(userDetails.getUsername());
    }

    @Operation(summary = "Add a product to my cart", description = "Adding a product that is already in the cart adds to its quantity.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Product not for sale, or not that many in stock")
    @PostMapping("/items")
    public CartResponseDTO addItem(@Valid @RequestBody CartItemRequestDTO request,
                                   @AuthenticationPrincipal UserDetails userDetails)
            throws ProductNotFoundException, InvalidCartItemException {
        return cartService.addItem(userDetails.getUsername(), request.getProductId(), request.getQuantity());
    }

    @Operation(summary = "Change the quantity of a cart item")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Not that many in stock")
    @PutMapping("/items/{productId}")
    public CartResponseDTO updateQuantity(@PathVariable UUID productId,
                                          @Valid @RequestBody CartItemQuantityRequestDTO request,
                                          @AuthenticationPrincipal UserDetails userDetails)
            throws CartItemNotFoundException, InvalidCartItemException {
        return cartService.updateQuantity(userDetails.getUsername(), productId, request.getQuantity());
    }

    @Operation(summary = "Remove a product from my cart")
    @DeleteMapping("/items/{productId}")
    public CartResponseDTO removeItem(@PathVariable UUID productId,
                                      @AuthenticationPrincipal UserDetails userDetails) {
        return cartService.removeItem(userDetails.getUsername(), productId);
    }

    @Operation(summary = "Empty my cart")
    @ApiResponse(responseCode = "204", description = "Cart emptied")
    @DeleteMapping
    public ResponseEntity<Void> clearCart(@AuthenticationPrincipal UserDetails userDetails) {
        cartService.clearCart(userDetails.getUsername());
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
