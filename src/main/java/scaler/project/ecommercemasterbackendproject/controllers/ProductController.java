package scaler.project.ecommercemasterbackendproject.controllers;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import scaler.project.ecommercemasterbackendproject.dtos.StockChangeRequestDTO;
import scaler.project.ecommercemasterbackendproject.dtos.PageResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.ProductFilterDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.CategoryNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidProductQueryException;
import scaler.project.ecommercemasterbackendproject.exceptions.InsufficientStockException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProductAccessDeniedException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProductNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorNotApprovedException;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.projections.ProductTitleAndDescriptionView;
import scaler.project.ecommercemasterbackendproject.services.ProductService;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController()
@RequestMapping("/products")
public class ProductController {
    ProductService productService;

    ProductController(@Qualifier("SelfProductService") ProductService productService) {
        this.productService = productService;
    }

    @GetMapping("/{id}")
    public Product getProducts(@PathVariable UUID id) throws ProductNotFoundException {
        return this.productService.getProductById(id);
    }

    // /products?q=phone&categoryId=..&minPrice=100&maxPrice=500&inStock=true&page=0&size=20&sortBy=price&direction=desc
    @GetMapping
    public PageResponseDTO<Product> getProducts(@RequestParam(required = false) String q,
                                                @RequestParam(required = false) UUID categoryId,
                                                @RequestParam(required = false) @DecimalMin("0.00") BigDecimal minPrice,
                                                @RequestParam(required = false) @DecimalMin("0.00") BigDecimal maxPrice,
                                                @RequestParam(required = false) Boolean inStock,
                                                @RequestParam(defaultValue = "0") @Min(0) int page,
                                                @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
                                                @RequestParam(defaultValue = "title") String sortBy,
                                                @RequestParam(defaultValue = "asc") String direction)
            throws InvalidProductQueryException {
        ProductFilterDTO filter = new ProductFilterDTO(q, categoryId, minPrice, maxPrice, inStock);
        return productService.searchProducts(filter, page, size, sortBy, direction);
    }

    // products added by the logged in vendor/admin
    @GetMapping("/my")
    public List<Product> getMyProducts(@AuthenticationPrincipal UserDetails userDetails) {
        return productService.getProductsByOwner(userDetails.getUsername());
    }

    @PostMapping
    public Product createProduct(@Valid @RequestBody Product product, @AuthenticationPrincipal UserDetails userDetails)
            throws VendorNotApprovedException, CategoryNotFoundException {
        return productService.createProduct(product, userDetails.getUsername());

    }

    @PutMapping("/{id}")
    public Product updateProduct(@PathVariable UUID id,
                                 @Valid @RequestBody Product product,
                                 @AuthenticationPrincipal UserDetails userDetails)
            throws ProductNotFoundException, ProductAccessDeniedException, VendorNotApprovedException, CategoryNotFoundException {
        return productService.updateProduct(id, product, userDetails.getUsername());
    }

    @PatchMapping("/{id}/stock")
    public Product changeStock(@PathVariable UUID id,
                               @Valid @RequestBody StockChangeRequestDTO request,
                               @AuthenticationPrincipal UserDetails userDetails)
            throws ProductNotFoundException, ProductAccessDeniedException, InsufficientStockException {
        return productService.changeStock(id, request.getChange(), userDetails.getUsername());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProduct(@PathVariable UUID id, @AuthenticationPrincipal UserDetails userDetails)
            throws ProductNotFoundException, ProductAccessDeniedException {
        productService.deleteProduct(id, userDetails.getUsername());
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @GetMapping("/title/{id}")
    public ProductTitleAndDescriptionView getProductTitleAndDescription(@PathVariable UUID id) throws ProductNotFoundException {
        return productService.getProductTitleAndDescription(id);
    }
}
