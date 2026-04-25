package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.CartItemResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.CartResponseDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.CartItemNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidCartItemException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProductNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.Cart;
import scaler.project.ecommercemasterbackendproject.models.CartItem;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.repositories.CartRepository;
import scaler.project.ecommercemasterbackendproject.repositories.ProductRepository;
import scaler.project.ecommercemasterbackendproject.repositories.UserRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.UUID;

// the cart always belongs to the logged in customer, the email comes from the token
// so no one can read or change someone else's cart
@Service
public class SelfCartService implements CartService {
    CartRepository cartRepository;
    ProductRepository productRepository;
    UserRepository userRepository;
    int maxQuantityPerItem;

    public SelfCartService(CartRepository cartRepository,
                           ProductRepository productRepository,
                           UserRepository userRepository,
                           @Value("${cart.max-quantity-per-item}") int maxQuantityPerItem) {
        this.cartRepository = cartRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.maxQuantityPerItem = maxQuantityPerItem;
    }

    // reading doesn't create a cart, a customer who never added anything just gets an empty one
    @Override
    @Transactional(readOnly = true)
    public CartResponseDTO getCart(String email) {
        return cartRepository.findByUser_Email(email)
                .map(this::toResponse)
                .orElseGet(CartResponseDTO::new);
    }

    // adding a product that is already in the cart adds to its quantity
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CartResponseDTO addItem(String email, UUID productId, int quantity)
            throws ProductNotFoundException, InvalidCartItemException {
        Cart cart = lockedCart(email);
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException(404L, "Product not found", productId));
        checkCanBuy(cart.getUser(), product);

        Optional<CartItem> existing = findItem(cart, productId);
        int newQuantity = quantity + existing.map(CartItem::getQuantity).orElse(0);
        checkQuantity(productId, newQuantity);
        checkStock(product, newQuantity);

        if (existing.isPresent()) {
            existing.get().setQuantity(newQuantity);
        } else {
            CartItem item = new CartItem();
            item.setCart(cart);
            item.setProduct(product);
            item.setQuantity(newQuantity);
            cart.getItems().add(item);
        }
        return toResponse(cartRepository.save(cart));
    }

    // sets the quantity, it doesn't add to it like addItem
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CartResponseDTO updateQuantity(String email, UUID productId, int quantity)
            throws CartItemNotFoundException, InvalidCartItemException {
        Cart cart = lockedCart(email);
        CartItem item = findItem(cart, productId).orElseThrow(() -> new CartItemNotFoundException(productId));
        checkQuantity(productId, quantity);
        checkStock(item.getProduct(), quantity);
        item.setQuantity(quantity);
        return toResponse(cartRepository.save(cart));
    }

    // removing something that is not in the cart is not an error
    @Override
    @Transactional
    public CartResponseDTO removeItem(String email, UUID productId) {
        Optional<Cart> cart = cartRepository.findForUpdateByUser_Email(email);
        if (cart.isEmpty()) {
            return new CartResponseDTO();
        }
        cart.get().getItems().removeIf(item -> item.getProduct().getSysId().equals(productId));
        return toResponse(cartRepository.save(cart.get()));
    }

    @Override
    @Transactional
    public void clearCart(String email) {
        cartRepository.findForUpdateByUser_Email(email).ifPresent(cart -> cart.getItems().clear());
    }

    // first change creates the cart. if two first requests come at the same moment, the unique
    // user_id makes the second one fail instead of giving the customer two carts
    private Cart lockedCart(String email) {
        return cartRepository.findForUpdateByUser_Email(email).orElseGet(() -> {
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new UsernameNotFoundException("No user found with email " + email));
            Cart cart = new Cart();
            cart.setUser(user);
            return cartRepository.saveAndFlush(cart);
        });
    }

    private void checkCanBuy(User buyer, Product product) throws InvalidCartItemException {
        if (product.getPrice() == null || product.getPrice().signum() < 0) {
            throw new InvalidCartItemException(product.getSysId(), "This product is not for sale yet");
        }
        // a vendor also has the customer role, but buying their own product makes no sense we are not allowing them for our project
        if (product.getVendor() != null && product.getVendor().getSysId().equals(buyer.getSysId())) {
            throw new InvalidCartItemException(product.getSysId(), "You can't buy your own product");
        }
    }

    private void checkQuantity(UUID productId, int quantity) throws InvalidCartItemException {
        if (quantity > maxQuantityPerItem) {
            throw new InvalidCartItemException(productId,
                    "You can have at most " + maxQuantityPerItem + " of one product in your cart");
        }
    }

    private void checkStock(Product product, int quantity) throws InvalidCartItemException {
        if (quantity > product.getStock()) {
            String message = product.getStock() == 0
                    ? "This product is out of stock"
                    : "Only " + product.getStock() + " left in stock";
            throw new InvalidCartItemException(product.getSysId(), message);
        }
    }

    private Optional<CartItem> findItem(Cart cart, UUID productId) {
        return cart.getItems().stream()
                .filter(item -> item.getProduct().getSysId().equals(productId))
                .findFirst();
    }

    // product price is a Double in the db, money is calculated in BigDecimal
    private CartResponseDTO toResponse(Cart cart) {
        CartResponseDTO response = new CartResponseDTO();
        BigDecimal total = BigDecimal.ZERO;
        int totalQuantity = 0;
        for (CartItem item : cart.getItems()) {
            BigDecimal price = item.getProduct().getPrice();
            CartItemResponseDTO line = new CartItemResponseDTO();
            line.setProductId(item.getProduct().getSysId());
            line.setTitle(item.getProduct().getTitle());
            line.setQuantity(item.getQuantity());
            line.setAvailableStock(item.getProduct().getStock());
            // can be ordered as it is now: still for sale and enough left
            line.setAvailable(price != null && item.getProduct().getStock() >= item.getQuantity());
            response.getItems().add(line);

            // the price can be removed after the product was added, then it doesn't count in the total
            if (price == null) {
                line.setLineTotal(BigDecimal.ZERO.setScale(2));
                continue;
            }
            BigDecimal unitPrice = price.setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(item.getQuantity()));
            line.setUnitPrice(unitPrice);
            line.setLineTotal(lineTotal);
            total = total.add(lineTotal);
            totalQuantity += item.getQuantity();
        }
        response.setTotalPrice(total.setScale(2, RoundingMode.HALF_UP));
        response.setTotalQuantity(totalQuantity);
        return response;
    }
}
