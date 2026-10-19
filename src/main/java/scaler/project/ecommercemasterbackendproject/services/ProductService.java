package scaler.project.ecommercemasterbackendproject.services;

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

import java.util.List;
import java.util.UUID;

public interface ProductService {

    public Product getProductById(UUID productId) throws ProductNotFoundException;
    public PageResponseDTO<Product> searchProducts(ProductFilterDTO filter, int page, int size, String sortBy, String direction) throws InvalidProductQueryException;
    public Product createProduct(Product product, String ownerEmail) throws VendorNotApprovedException, CategoryNotFoundException;
    public Product updateProduct(UUID productId, Product product, String userEmail) throws ProductNotFoundException, ProductAccessDeniedException, VendorNotApprovedException, CategoryNotFoundException;
    public void deleteProduct(UUID productId, String userEmail) throws ProductNotFoundException, ProductAccessDeniedException;
    public List<Product> getProductsByOwner(String ownerEmail);
    public Product changeStock(UUID productId, int change, String userEmail) throws ProductNotFoundException, ProductAccessDeniedException, InsufficientStockException;
    public ProductTitleAndDescriptionView getProductTitleAndDescription(UUID projectId);

}
