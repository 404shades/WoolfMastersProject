package scaler.project.ecommercemasterbackendproject.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import scaler.project.ecommercemasterbackendproject.configs.OpenApiConfig;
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
@Tag(name = "Products")
public class ProductController {
    ProductService productService;

    ProductController(@Qualifier("SelfProductService") ProductService productService) {
        this.productService = productService;
    }

    @Operation(summary = "See one product")
    @GetMapping("/{id}")
    public Product getProducts(@PathVariable UUID id) throws ProductNotFoundException {
        return this.productService.getProductById(id);
    }

    // /products?q=phone&categoryId=..&minPrice=100&maxPrice=500&inStock=true&page=0&size=20&sortBy=price&direction=desc
    @Operation(summary = "Browse and search the catalog", description = "Every parameter is optional. `q` searches title and description, ignoring case. Sorting is only by `title` or `price`. Pages start at 0, `size` is 1 to 100.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Unknown sortBy or direction, minPrice above maxPrice, or size/page out of range")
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
    @Operation(summary = "List the products I sell")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @GetMapping("/my")
    public List<Product> getMyProducts(@AuthenticationPrincipal UserDetails userDetails) {
        return productService.getProductsByOwner(userDetails.getUsername());
    }

    @Operation(summary = "Add a product", description = "Sellers need to be approved first. Send the category's `sysId` to use an existing category, otherwise a new one is created.")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "Seller not approved yet")
    @PostMapping
    public Product createProduct(@Valid @RequestBody Product product, @AuthenticationPrincipal UserDetails userDetails)
            throws VendorNotApprovedException, CategoryNotFoundException {
        return productService.createProduct(product, userDetails.getUsername());

    }

    @Operation(summary = "Change a product", description = "Only its seller or an admin. Stock is not changed here, use the stock endpoint.")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @PutMapping("/{id}")
    public Product updateProduct(@PathVariable UUID id,
                                 @Valid @RequestBody Product product,
                                 @AuthenticationPrincipal UserDetails userDetails)
            throws ProductNotFoundException, ProductAccessDeniedException, VendorNotApprovedException, CategoryNotFoundException {
        return productService.updateProduct(id, product, userDetails.getUsername());
    }

    @Operation(summary = "Add or remove stock", description = "`change` is added to the stock (negative removes). Stock never goes below 0.")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "That would take the stock below 0, `available` says how many there are")
    @PatchMapping("/{id}/stock")
    public Product changeStock(@PathVariable UUID id,
                               @Valid @RequestBody StockChangeRequestDTO request,
                               @AuthenticationPrincipal UserDetails userDetails)
            throws ProductNotFoundException, ProductAccessDeniedException, InsufficientStockException {
        return productService.changeStock(id, request.getChange(), userDetails.getUsername());
    }

    @Operation(summary = "Delete a product", description = "Only its seller or an admin.")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @ApiResponse(responseCode = "204", description = "Deleted")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProduct(@PathVariable UUID id, @AuthenticationPrincipal UserDetails userDetails)
            throws ProductNotFoundException, ProductAccessDeniedException {
        productService.deleteProduct(id, userDetails.getUsername());
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @Operation(summary = "See only the title and description of a product")
    @GetMapping("/title/{id}")
    public ProductTitleAndDescriptionView getProductTitleAndDescription(@PathVariable UUID id) throws ProductNotFoundException {
        return productService.getProductTitleAndDescription(id);
    }
}
