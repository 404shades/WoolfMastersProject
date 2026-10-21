package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.VendorOrderItemResponseDTO;
import scaler.project.ecommercemasterbackendproject.events.OrderEvent;
import scaler.project.ecommercemasterbackendproject.events.OrderEventPublisher;
import scaler.project.ecommercemasterbackendproject.events.OrderEventType;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidOrderStateException;
import scaler.project.ecommercemasterbackendproject.exceptions.OrderItemNotFoundException;
import scaler.project.ecommercemasterbackendproject.models.Order;
import scaler.project.ecommercemasterbackendproject.models.OrderItem;
import scaler.project.ecommercemasterbackendproject.models.OrderItemStatus;
import scaler.project.ecommercemasterbackendproject.models.OrderStatus;
import scaler.project.ecommercemasterbackendproject.repositories.OrderItemRepository;
import scaler.project.ecommercemasterbackendproject.repositories.OrderRepository;

import java.util.List;
import java.util.UUID;

@Service
public class SelfOrderFulfilmentService implements OrderFulfilmentService {
    OrderItemRepository orderItemRepository;
    OrderRepository orderRepository;
    OrderEventPublisher orderEventPublisher;

    public SelfOrderFulfilmentService(OrderItemRepository orderItemRepository, OrderRepository orderRepository,
                                      OrderEventPublisher orderEventPublisher) {
        this.orderItemRepository = orderItemRepository;
        this.orderRepository = orderRepository;
        this.orderEventPublisher = orderEventPublisher;
    }

    @Override
    @Transactional(readOnly = true)
    public List<VendorOrderItemResponseDTO> getMyItems(String vendorEmail, OrderItemStatus status) {
        List<OrderItem> items = status == null
                ? orderItemRepository.findAllByVendor_EmailOrderByOrder_CreatedAtDesc(vendorEmail)
                : orderItemRepository.findAllByVendor_EmailAndStatusOrderByOrder_CreatedAtDesc(vendorEmail, status);
        return items.stream().map(VendorOrderItemResponseDTO::from).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public VendorOrderItemResponseDTO markShipped(String vendorEmail, UUID itemId)
            throws OrderItemNotFoundException, InvalidOrderStateException {
        OrderItem item = lockedItem(vendorEmail, itemId);
        // order should not be shipped before the money is confirmed
        if (item.getOrder().getStatus() != OrderStatus.PAID) {
            throw new InvalidOrderStateException("This order is " + item.getOrder().getStatus() + ", it can't be shipped");
        }
        moveItem(item, OrderItemStatus.PENDING, OrderItemStatus.SHIPPED);
        // every seller ships their own items, so the customer gets email about each shipment
        orderEventPublisher.publish(OrderEvent.of(OrderEventType.ORDER_SHIPPED, item.getOrder(), List.of(item)));
        return VendorOrderItemResponseDTO.from(item);
    }

    // the order is done once every item that wasn't cancelled has been delivered
    @Override
    @Transactional(rollbackFor = Exception.class)
    public VendorOrderItemResponseDTO markDelivered(String vendorEmail, UUID itemId)
            throws OrderItemNotFoundException, InvalidOrderStateException {
        OrderItem item = lockedItem(vendorEmail, itemId);
        moveItem(item, OrderItemStatus.SHIPPED, OrderItemStatus.DELIVERED);

        Order order = item.getOrder();
        boolean allDelivered = order.getItems().stream()
                .filter(i -> i.getStatus() != OrderItemStatus.CANCELLED)
                .allMatch(i -> i.getStatus() == OrderItemStatus.DELIVERED);
        if (allDelivered) {
            order.setStatus(OrderStatus.COMPLETED);
        }
        return VendorOrderItemResponseDTO.from(item);
    }

    // the order row is locked first and the item is taken from it, so the status we check is the
    // latest one. without this a customer cancel and a vendor ship at the same moment could both pass
    private OrderItem lockedItem(String vendorEmail, UUID itemId) throws OrderItemNotFoundException {
        UUID orderId = orderItemRepository.findOrderIdOfVendorItem(itemId, vendorEmail)
                .orElseThrow(() -> new OrderItemNotFoundException(itemId));
        Order order = orderRepository.findForUpdateBySysId(orderId)
                .orElseThrow(() -> new OrderItemNotFoundException(itemId));
        return order.getItems().stream()
                .filter(i -> i.getSysId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new OrderItemNotFoundException(itemId));
    }

    // one step at a time, an item can't jump from PENDING to DELIVERED or go back
    private void moveItem(OrderItem item, OrderItemStatus from, OrderItemStatus to) throws InvalidOrderStateException {
        if (item.getStatus() != from) {
            throw new InvalidOrderStateException("Item is " + item.getStatus() + ", only a " + from + " item can be marked " + to);
        }
        item.setStatus(to);
    }
}
