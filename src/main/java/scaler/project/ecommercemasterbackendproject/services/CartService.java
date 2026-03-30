package scaler.project.ecommercemasterbackendproject.services;

import scaler.project.ecommercemasterbackendproject.dtos.CartResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.CartItemNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidCartItemException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProductNotFoundException;

import java.util.UUID;

public interface CartService {

    public CartResponseDTO getCart(String email);
    public CartResponseDTO addItem(String email, UUID productId, int quantity) throws ProductNotFoundException, InvalidCartItemException;
    public CartResponseDTO updateQuantity(String email, UUID productId, int quantity) throws CartItemNotFoundException, InvalidCartItemException;
    public CartResponseDTO removeItem(String email, UUID productId);
    public void clearCart(String email);

}
