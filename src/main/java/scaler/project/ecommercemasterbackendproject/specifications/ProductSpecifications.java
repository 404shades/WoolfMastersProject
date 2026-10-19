package scaler.project.ecommercemasterbackendproject.specifications;

import org.springframework.data.jpa.domain.Specification;
import scaler.project.ecommercemasterbackendproject.models.Product;

import java.math.BigDecimal;
import java.util.UUID;

// One small "where" condition per filter. SelfProductService adds only the ones the request asks
// for and joins them with AND, so a new filter is one more method here and nothing else changes.
public final class ProductSpecifications {

    private ProductSpecifications() {
    }

    // Case-insensitive search in title and description. % and _ typed by the user are escaped,
    // otherwise searching "50%" would match everything that starts with "50"
    public static Specification<Product> textContains(String text) {
        String pattern = "%" + escapeLike(text.trim().toLowerCase()) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("title")), pattern, '\\'),
                cb.like(cb.lower(root.get("description")), pattern, '\\'));
    }

    public static Specification<Product> inCategory(UUID categoryId) {
        return (root, query, cb) -> cb.equal(root.get("category").get("sysId"), categoryId);
    }

    public static Specification<Product> priceAtLeast(BigDecimal minPrice) {
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("price"), minPrice);
    }

    public static Specification<Product> priceAtMost(BigDecimal maxPrice) {
        return (root, query, cb) -> cb.lessThanOrEqualTo(root.get("price"), maxPrice);
    }

    // in stock and for sale: a product without a price can't be bought either
    public static Specification<Product> available() {
        return (root, query, cb) -> cb.and(
                cb.greaterThan(root.get("stock"), 0),
                cb.isNotNull(root.get("price")));
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
