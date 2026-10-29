package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.stereotype.Component;
import scaler.project.ecommercemasterbackendproject.models.Order;
import scaler.project.ecommercemasterbackendproject.models.OrderItemStatus;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.repositories.ProductRepository;

import java.util.Comparator;

// Closes an order that was never paid (customer cancel, or payment time ran out): every item
// is cancelled and the reserved units go back on sale. One place for this, so cancel and expiry
// can't drift apart. The caller has the order row locked and has checked it is still PLACED
@Component
public class UnpaidOrderCloser {
    ProductRepository productRepository;

    public UnpaidOrderCloser(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public void close(Order order, OrderStatus closedAs) {
        order.getItems().forEach(item -> item.setStatus(OrderItemStatus.CANCELLED));
        order.setStatus(closedAs);
        // the units go back on sale. a product that was deleted meanwhile has nothing to go back to.
        // same product order as checkout, so the row locks are always taken in the same order
        order.getItems().stream()
                .filter(item -> item.getProduct() != null)
                .sorted(Comparator.comparing(item -> item.getProduct().getSysId()))
                .forEach(item -> productRepository.changeStock(item.getProduct().getSysId(), item.getQuantity()));
    }
}
