package scaler.project.ecommercemasterbackendproject.services;

import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.exceptions.CategoryNotFoundException;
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

import java.util.List;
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

    @Override
    public List<Product> getAllProducts() {

        return productRepository.findAll();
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
