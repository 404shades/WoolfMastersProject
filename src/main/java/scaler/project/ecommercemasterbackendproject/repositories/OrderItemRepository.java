package scaler.project.ecommercemasterbackendproject.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import scaler.project.ecommercemasterbackendproject.models.OrderItem;
import scaler.project.ecommercemasterbackendproject.models.OrderItemStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    List<OrderItem> findAllByVendor_EmailOrderByOrder_CreatedAtDesc(String vendorEmail);

    List<OrderItem> findAllByVendor_EmailAndStatusOrderByOrder_CreatedAtDesc(String vendorEmail, OrderItemStatus status);

    // only the order id, so the order row can be locked first and the item read fresh from it.
    // a vendor only finds their own items, another vendor's item id gives "not found"
    @Query("select i.order.sysId from OrderItem i where i.sysId = :itemId and i.vendor.email = :vendorEmail")
    Optional<UUID> findOrderIdOfVendorItem(@Param("itemId") UUID itemId, @Param("vendorEmail") String vendorEmail);
}
