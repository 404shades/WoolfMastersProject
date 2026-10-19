package scaler.project.ecommercemasterbackendproject.dtos;

import java.math.BigDecimal;
import java.util.UUID;

// the optional filters of GET /products, null means "don't filter on this"
public record ProductFilterDTO(String text,
                               UUID categoryId,
                               BigDecimal minPrice,
                               BigDecimal maxPrice,
                               Boolean inStock) {
}
