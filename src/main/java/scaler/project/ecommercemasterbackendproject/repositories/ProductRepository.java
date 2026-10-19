package scaler.project.ecommercemasterbackendproject.repositories;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.projections.ProductTitleAndDescriptionView;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {

    // category and vendor come in the same query. without this every product on the page
    // would load its category and vendor with extra queries (the N+1 problem)
    @Override
    @EntityGraph(attributePaths = {"category", "vendor"})
    Page<Product> findAll(Specification<Product> spec, Pageable pageable);

    List<Product> findAllByVendor_Email(String email);

    @Query("Select p.title as title, p.description as description from Product p where p.sysId = :productId")
    ProductTitleAndDescriptionView findTitleAndDescriptionByProductId(@Param("productId") UUID productId);

    @Query("select p.stock from Product p where p.sysId = :productId")
    Optional<Integer> findStockById(@Param("productId") UUID productId);

    // Read and change happen in one statement, so two checkouts can't both take the last unit:
    // the database locks the row, the second update sees the new stock and changes nothing.
    // Returns 1 when the stock was taken, 0 when there wasn't enough.
    @Modifying
    @Query(value = "update product set stock = stock - :quantity where sys_id = :productId and stock >= :quantity", nativeQuery = true)
    int takeStock(@Param("productId") UUID productId, @Param("quantity") int quantity);

    // same idea for seller changes and cancelled orders: never below 0, never a lost update.
    // flush first so changes made before exmpl: order set to CANCELLED) are saved and not thrown away
    // by the clear, clear after so the next read of the product sees the new stock
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "update product set stock = stock + :change where sys_id = :productId and stock + :change >= 0", nativeQuery = true)
    int changeStock(@Param("productId") UUID productId, @Param("change") int change);
}
