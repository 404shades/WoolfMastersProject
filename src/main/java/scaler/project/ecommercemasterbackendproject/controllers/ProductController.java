package scaler.project.ecommercemasterbackendproject.controllers;

import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import scaler.project.ecommercemasterbackendproject.dtos.StockChangeRequestDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.CategoryNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.InsufficientStockException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProductAccessDeniedException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProductNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorNotApprovedException;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.projections.ProductTitleAndDescriptionView;
import scaler.project.ecommercemasterbackendproject.services.ProductService;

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

    @GetMapping
    public List<Product> getAllProducts() {
        return this.productService.getAllProducts();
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
