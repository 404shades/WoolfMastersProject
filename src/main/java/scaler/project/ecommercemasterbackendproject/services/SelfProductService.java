package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.dtos.PageResponseDTO;
import scaler.project.ecommercemasterbackendproject.dtos.ProductFilterDTO;
import scaler.project.ecommercemasterbackendproject.exceptions.CategoryNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.InvalidProductQueryException;
import scaler.project.ecommercemasterbackendproject.exceptions.InsufficientStockException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProductAccessDeniedException;
import scaler.project.ecommercemasterbackendproject.exceptions.ProductNotFoundException;
import scaler.project.ecommercemasterbackendproject.exceptions.VendorNotApprovedException;
import scaler.project.ecommercemasterbackendproject.models.Category;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.models.RoleName;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.projections.ProductTitleAndDescriptionView;
import scaler.project.ecommercemasterbackendproject.repositories.CategoryRepository;
import scaler.project.ecommercemasterbackendproject.repositories.ProductRepository;
import scaler.project.ecommercemasterbackendproject.repositories.UserRepository;
import scaler.project.ecommercemasterbackendproject.specifications.ProductSpecifications;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service("SelfProductService")
public class SelfProductService implements ProductService {
    ProductRepository productRepository;
    CategoryRepository categoryRepository;
    UserRepository userRepository;
    VendorProfileService vendorProfileService;

    public SelfProductService(ProductRepository productRepository,
                              CategoryRepository categoryRepository,
                              UserRepository userRepository,
                              VendorProfileService vendorProfileService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.vendorProfileService = vendorProfileService;
    }

    @Override
    public Product getProductById(UUID productId) throws ProductNotFoundException {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ProductNotFoundException(404L, "Product not found", productId));
    }

    // Sorting only by these fields. Java Spring could sort by any property name the client sends,
    // and sortBy=vendor.password would put products in the order of their sellers' password hashes,
    // leaking information through the order alone
    private static final Map<String, String> SORT_FIELDS = Map.of("title", "title", "price", "price");

    @Override
    @Transactional(readOnly = true)
    public PageResponseDTO<Product> searchProducts(ProductFilterDTO filter, int page, int size, String sortBy, String direction)
            throws InvalidProductQueryException {
        String sortField = SORT_FIELDS.get(sortBy.toLowerCase());
        if (sortField == null) {
            throw new InvalidProductQueryException("sortBy can be one of " + SORT_FIELDS.keySet());
        }
        Sort.Direction sortDirection = Sort.Direction.fromOptionalString(direction)
                .orElseThrow(() -> new InvalidProductQueryException("direction can be asc or desc"));
        if (filter.minPrice() != null && filter.maxPrice() != null && filter.minPrice().compareTo(filter.maxPrice()) > 0) {
            throw new InvalidProductQueryException("minPrice can't be more than maxPrice");
        }

        // the id breaks ties (same price, same title), so the order is always the same and
        // a product can't show up on two pages or be skipped between them
        // titles are compared ignoring case (lower(title) in SQL), else "iPhone" would come after "Lenovo"
        Sort.Order order = new Sort.Order(sortDirection, sortField);
        if (sortField.equals("title")) {
            order = order.ignoreCase();
        }
        Sort sort = Sort.by(order).and(Sort.by(Sort.Direction.ASC, "sysId"));
        Page<Product> result = productRepository.findAll(toSpecification(filter), PageRequest.of(page, size, sort));
        return PageResponseDTO.from(result);
    }

    // only the filters the request has, joined with AND
    private Specification<Product> toSpecification(ProductFilterDTO filter) {
        List<Specification<Product>> conditions = new ArrayList<>();
        if (filter.text() != null && !filter.text().isBlank()) {
            conditions.add(ProductSpecifications.textContains(filter.text()));
        }
        if (filter.categoryId() != null) {
            conditions.add(ProductSpecifications.inCategory(filter.categoryId()));
        }
        if (filter.minPrice() != null) {
            conditions.add(ProductSpecifications.priceAtLeast(filter.minPrice()));
        }
        if (filter.maxPrice() != null) {
            conditions.add(ProductSpecifications.priceAtMost(filter.maxPrice()));
        }
        if (Boolean.TRUE.equals(filter.inStock())) {
            conditions.add(ProductSpecifications.available());
        }
        return Specification.allOf(conditions);
    }

    @Override
    @Transactional
    public Product createProduct(Product product, String ownerEmail) throws VendorNotApprovedException, CategoryNotFoundException {
        User owner = findUser(ownerEmail);
        checkCanSell(owner);
        // a create always makes a new row. if the body has a sysId, save() would overwrite that existing product
        product.setSysId(null);
        product.setCategory(resolveCategory(product.getCategory()));
        // owner always comes from the token, never from the request body
        product.setVendor(owner);
        return productRepository.save(product);
    }

    @Override
    @Transactional
    public Product updateProduct(UUID productId, Product product, String userEmail) throws ProductNotFoundException, ProductAccessDeniedException, VendorNotApprovedException, CategoryNotFoundException {
        Product existing = getProductById(productId);
        User user = findUser(userEmail);
        checkCanModify(existing, user);
        checkCanSell(user);

        existing.setTitle(product.getTitle());
        existing.setDescription(product.getDescription());
        existing.setPrice(product.getPrice());
        // stock is left out on purpose, an edit form with an old number would undo sales.
        // it only changes through changeStock, checkout and cancel
        existing.setCategory(resolveCategory(product.getCategory()));
        return productRepository.save(existing);
    }

    @Override
    @Transactional
    public void deleteProduct(UUID productId, String userEmail) throws ProductNotFoundException, ProductAccessDeniedException {
        Product existing = getProductById(productId);
        checkCanModify(existing, findUser(userEmail));
        productRepository.delete(existing);
    }

    // only the seller who owns the product (or admin), like editing it
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Product changeStock(UUID productId, int change, String userEmail)
            throws ProductNotFoundException, ProductAccessDeniedException, InsufficientStockException {
        Product existing = getProductById(productId);
        checkCanModify(existing, findUser(userEmail));
        if (productRepository.changeStock(productId, change) == 0) {
            throw new InsufficientStockException(productId, productRepository.findStockById(productId).orElse(0));
        }
        return getProductById(productId);
    }

    @Override
    public List<Product> getProductsByOwner(String ownerEmail) {
        return productRepository.findAllByVendor_Email(ownerEmail);
    }

    @Override
    public ProductTitleAndDescriptionView getProductTitleAndDescription(UUID productId) {
        return productRepository.findTitleAndDescriptionByProductId(productId);
    }

    // admin can change any product, a vendor only the ones they own
    private void checkCanModify(Product product, User user) throws ProductAccessDeniedException {
        if (isAdmin(user)) {
            return;
        }
        User owner = product.getVendor();
        if (owner == null || !owner.getSysId().equals(user.getSysId())) {
            throw new ProductAccessDeniedException(product.getSysId());
        }
    }

    // only approved vendors can sell. delete is not checked here, a rejected vendor can still remove old listings
    private void checkCanSell(User user) throws VendorNotApprovedException {
        if (!isAdmin(user) && !vendorProfileService.isApproved(user.getSysId())) {
            throw new VendorNotApprovedException();
        }
    }

    private boolean isAdmin(User user) {
        return user.getRoles().stream()
                .anyMatch(role -> role.getName() == RoleName.ADMIN);
    }

    // uses the existing category if an id is sent, otherwise creates a new one
    private Category resolveCategory(Category category) throws CategoryNotFoundException {
        if (category == null) {
            throw new IllegalArgumentException("Category is required");
        }
        if (category.getSysId() == null) {
            return categoryRepository.save(category);
        }
        UUID categoryId = category.getSysId();
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("No user found with email " + email));
    }
}
