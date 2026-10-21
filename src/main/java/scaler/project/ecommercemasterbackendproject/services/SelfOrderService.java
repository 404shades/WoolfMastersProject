package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.OrderResponseDTO;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventPublisher;
import scaler.project.ecommercemasterbackendproject.events.OrderEventType;
import scaler.project.ecommercemasterbackendproject.exceptions.CheckoutException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.Cart;
import scaler.project.ecommercemasterbackendproject.models.CartItem;
import scaler.project.ecommercemasterbackendproject.models.CustomerProfile;
import scaler.project.ecommercemasterbackendproject.models.Order;
import scaler.project.ecommercemasterbackendproject.models.OrderItem;
import scaler.project.ecommercemasterbackendproject.models.OrderItemStatus;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.repositories.CartRepository;
import scaler.project.ecommercemasterbackendproject.repositories.CustomerProfileRepository;
import scaler.project.ecommercemasterbackendproject.repositories.OrderRepository;
import scaler.project.ecommercemasterbackendproject.repositories.ProductRepository;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class SelfOrderService implements OrderService {
    OrderRepository orderRepository;
    CartRepository cartRepository;
    CustomerProfileRepository customerProfileRepository;
    ProductRepository productRepository;
    OrderEventPublisher orderEventPublisher;

    public SelfOrderService(OrderRepository orderRepository,
                            CartRepository cartRepository,
                            CustomerProfileRepository customerProfileRepository,
                            ProductRepository productRepository,
                            OrderEventPublisher orderEventPublisher) {
        this.orderRepository = orderRepository;
        this.cartRepository = cartRepository;
        this.customerProfileRepository = customerProfileRepository;
        this.productRepository = productRepository;
        this.orderEventPublisher = orderEventPublisher;
    }

    // The cart row is locked for the whole checkout. A double click on "place order" makes the
    // second request wait, and when it gets the lock the cart is already empty, so it fails
    // with cart_empty instead of creating the same order twice.
    // Prices are read now and copied into the order, later price changes don't touch it.
    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderResponseDTO checkout(String email, String shippingAddress) throws CheckoutException {
        Cart cart = cartRepository.findForUpdateByUser_Email(email)
                .filter(c -> !c.getItems().isEmpty())
                .orElseThrow(() -> new CheckoutException("cart_empty", "Your cart is empty"));

        Order order = new Order();
        order.setUser(cart.getUser());
        order.setShippingAddress(resolveAddress(email, shippingAddress));

        BigDecimal total = BigDecimal.ZERO;
        for (CartItem cartItem : cart.getItems()) {
            Product product = cartItem.getProduct();
            if (product.getPrice() == null) {
                throw new CheckoutException("item_unavailable",
                        "\"" + product.getTitle() + "\" is not for sale anymore, remove it from your cart");
            }
            OrderItem item = new OrderItem();
            item.setOrder(order);
            item.setProduct(product);
            item.setVendor(product.getVendor());
            item.setProductTitle(product.getTitle());
            item.setUnitPrice(product.getPrice());
            item.setQuantity(cartItem.getQuantity());
            item.setLineTotal(product.getPrice().multiply(BigDecimal.valueOf(cartItem.getQuantity())));
            order.getItems().add(item);
            total = total.add(item.getLineTotal());
        }
        order.setTotalAmount(total);
        takeStock(cart);

        Order saved = orderRepository.save(order);
        cart.getItems().clear();
        // listeners only listen about it once this transaction commits, a rolled back checkout sends nothing
        orderEventPublisher.publish(OrderEvent.of(OrderEventType.ORDER_PLACED, saved));
        return OrderResponseDTO.from(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderResponseDTO> getMyOrders(String email) {
        return orderRepository.findAllByUser_EmailOrderByCreatedAtDesc(email).stream()
                .map(OrderResponseDTO::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public OrderResponseDTO getMyOrder(String email, UUID orderId) throws OrderNotFoundException {
        return OrderResponseDTO.from(orderRepository.findBySysIdAndUser_Email(orderId, email)
                .orElseThrow(() -> new OrderNotFoundException(orderId)));
    }

    // only before anything is shipped. the order row is locked, so a vendor can't ship an
    // item in the middle of this (SelfOrderFulfilmentService locks the same row)
    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderResponseDTO cancelMyOrder(String email, UUID orderId) throws OrderNotFoundException, InvalidOrderStateException {
        Order order = orderRepository.findForUpdateBySysId(orderId)
                .filter(o -> o.getUser().getEmail().equals(email))
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        if (order.getStatus() != OrderStatus.PLACED) {
            throw new InvalidOrderStateException("Only a placed order can be cancelled, this one is " + order.getStatus());
        }
        boolean anythingShipped = order.getItems().stream().anyMatch(item -> item.getStatus() != OrderItemStatus.PENDING);
        if (anythingShipped) {
            throw new InvalidOrderStateException("Part of this order is already shipped, it can't be cancelled");
        }

        order.getItems().forEach(item -> item.setStatus(OrderItemStatus.CANCELLED));
        order.setStatus(OrderStatus.CANCELLED);
        // the units go back on sale. a product that was deleted meanwhile has nothing to go back to
        order.getItems().stream()
                .filter(item -> item.getProduct() != null)
                .sorted(Comparator.comparing(item -> item.getProduct().getSysId()))
                .forEach(item -> productRepository.changeStock(item.getProduct().getSysId(), item.getQuantity()));
        orderEventPublisher.publish(OrderEvent.of(OrderEventType.ORDER_CANCELLED, order));
        return OrderResponseDTO.from(order);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderResponseDTO> getAllOrders(OrderStatus status) {
        List<Order> orders = status == null
                ? orderRepository.findAllByOrderByCreatedAtDesc()
                : orderRepository.findAllByStatusOrderByCreatedAtDesc(status);
        return orders.stream().map(OrderResponseDTO::from).toList();
    }

    // Each product's stock is taken with one update that only works if enough is left
    // so two customers can't both buy the last unit.
    // Products always go in the same order (by id): two checkouts with the same products then lock
    // the rows in the same order and can't end up waiting for each other (a deadlock).
    // If one product is short the exception rolls back the whole transaction, so the stock
    // already taken for the other products comes back too.
    private void takeStock(Cart cart) throws CheckoutException {
        List<CartItem> items = cart.getItems().stream()
                .sorted(Comparator.comparing(item -> item.getProduct().getSysId()))
                .toList();
        for (CartItem item : items) {
            Product product = item.getProduct();
            if (productRepository.takeStock(product.getSysId(), item.getQuantity()) == 0) {
                int left = productRepository.findStockById(product.getSysId()).orElse(0);
                throw new CheckoutException("out_of_stock", left == 0
                        ? "\"" + product.getTitle() + "\" is out of stock, remove it from your cart"
                        : "Only " + left + " of \"" + product.getTitle() + "\" left, change the quantity in your cart");
            }
        }
    }

    private String resolveAddress(String email, String shippingAddress) throws CheckoutException {
        if (shippingAddress != null && !shippingAddress.isBlank()) {
            return shippingAddress.trim();
        }
        return customerProfileRepository.findByUser_Email(email)
                .map(CustomerProfile::getDefaultAddress)
                .filter(address -> !address.isBlank())
                .orElseThrow(() -> new CheckoutException("address_required",
                        "Add a shipping address, or save a default address in your profile"));
    }
}
