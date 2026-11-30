package scaler.project.ecommercemasterbackendproject.configs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import scaler.project.ecommercemasterbackendproject.models.Category;
import scaler.project.ecommercemasterbackendproject.models.Product;
import scaler.project.ecommercemasterbackendproject.models.Role;
import scaler.project.ecommercemasterbackendproject.models.RoleName;
import scaler.project.ecommercemasterbackendproject.models.User;
import scaler.project.ecommercemasterbackendproject.models.VendorProfile;
import scaler.project.ecommercemasterbackendproject.models.VendorStatus;
import scaler.project.ecommercemasterbackendproject.repositories.CategoryRepository;
import scaler.project.ecommercemasterbackendproject.repositories.ProductRepository;
import scaler.project.ecommercemasterbackendproject.repositories.RoleRepository;
import scaler.project.ecommercemasterbackendproject.repositories.UserRepository;
import scaler.project.ecommercemasterbackendproject.repositories.VendorProfileRepository;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// A demo shop for reviewers, only when demo.data.enabled=true (DEMO_DATA_ENABLED, off by default
// and in tests): an already approved demo seller and a small catalog, so the site can be tried
// right away without an admin approving anyone first.
// Safe to run on every start: the seller is only created when missing, the products only when
// that seller has none (reviewers adding or deleting products later is left alone).
// The seller's password comes from DEMO_SELLER_PASSWORD, never from the code
@Component
@ConditionalOnProperty(name = "demo.data.enabled", havingValue = "true")
public class DemoDataSeeder implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    record DemoProduct(String category, String title, String description, String price, int stock) {
    }

    private static final String NOT_CONFIGURED = "not-configured";

    private static final Map<String, String> CATEGORIES = Map.of(
            "Electronics", "Phones, audio and accessories",
            "Home & Kitchen", "Things for the kitchen and the house",
            "Books", "Fiction and non-fiction",
            "Fashion", "Clothes, shoes and bags");

    private static final List<DemoProduct> PRODUCTS = List.of(
            new DemoProduct("Electronics", "Wireless Earbuds", "Bluetooth 5.3 earbuds with a charging case, 24 hours of music", "1999.00", 50),
            new DemoProduct("Electronics", "USB-C Fast Charger 65W", "Charges a laptop and a phone at the same time", "1499.00", 80),
            new DemoProduct("Electronics", "Smart Fitness Band", "Heart rate, steps and sleep, 10 days of battery", "2499.00", 40),
            new DemoProduct("Home & Kitchen", "Stainless Steel Water Bottle", "1 litre, keeps drinks cold for 24 hours", "699.00", 100),
            new DemoProduct("Home & Kitchen", "Non-stick Frying Pan 26cm", "Induction ready, with a glass lid", "1299.00", 35),
            new DemoProduct("Home & Kitchen", "Ceramic Coffee Mug Set", "Set of 4 mugs, 350 ml each, dishwasher safe", "899.00", 60),
            new DemoProduct("Books", "Clean Code", "A handbook of agile software craftsmanship", "549.00", 30),
            new DemoProduct("Books", "Designing Data-Intensive Applications", "The big ideas behind reliable, scalable systems", "1899.00", 25),
            new DemoProduct("Fashion", "Cotton Crew T-Shirt", "100% cotton, regular fit, available in black", "499.00", 120),
            new DemoProduct("Fashion", "Canvas Backpack", "20 litres, padded laptop sleeve up to 15 inches", "1599.00", 45));

    UserRepository userRepository;
    RoleRepository roleRepository;
    VendorProfileRepository vendorProfileRepository;
    CategoryRepository categoryRepository;
    ProductRepository productRepository;
    PasswordEncoder passwordEncoder;
    String sellerEmail;
    String sellerPassword;

    public DemoDataSeeder(UserRepository userRepository,
                          RoleRepository roleRepository,
                          VendorProfileRepository vendorProfileRepository,
                          CategoryRepository categoryRepository,
                          ProductRepository productRepository,
                          PasswordEncoder passwordEncoder,
                          @Value("${demo.seller.email}") String sellerEmail,
                          @Value("${demo.seller.password}") String sellerPassword) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.vendorProfileRepository = vendorProfileRepository;
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.passwordEncoder = passwordEncoder;
        this.sellerEmail = sellerEmail;
        this.sellerPassword = sellerPassword;
    }

    @Override
    @Transactional
    public void run(String... args) {
        // "not-configured" is what the deploy writes for a secret missing in GitHub: a password
        // everybody can read in this repository must never become a real login
        if (sellerPassword == null || sellerPassword.isBlank() || NOT_CONFIGURED.equals(sellerPassword)) {
            log.warn("demo.data.enabled is on but DEMO_SELLER_PASSWORD is not set, no demo data created");
            return;
        }
        User seller = userRepository.findByEmail(sellerEmail).orElseGet(this::createSeller);
        approvedProfile(seller);

        if (!productRepository.findAllByVendor_Email(sellerEmail).isEmpty()) {
            return;
        }
        Map<String, Category> categories = new HashMap<>();
        for (DemoProduct demo : PRODUCTS) {
            Category category = categories.computeIfAbsent(demo.category(), this::createCategory);
            Product product = new Product();
            product.setTitle(demo.title());
            product.setDescription(demo.description());
            product.setPrice(new BigDecimal(demo.price()));
            product.setStock(demo.stock());
            product.setCategory(category);
            product.setVendor(seller);
            productRepository.save(product);
        }
        log.info("Demo data: seller {} with {} products in {} categories", sellerEmail, PRODUCTS.size(), categories.size());
    }

    // a seller can shop too, like one that signed up and was approved
    private User createSeller() {
        Role customer = roleRepository.findByName(RoleName.CUSTOMER).orElseThrow();
        Role vendor = roleRepository.findByName(RoleName.VENDOR).orElseThrow();
        User seller = new User();
        seller.setName("Demo Seller");
        seller.setEmail(sellerEmail);
        seller.setPassword(passwordEncoder.encode(sellerPassword));
        seller.getRoles().add(customer);
        seller.getRoles().add(vendor);
        return userRepository.save(seller);
    }

    private void approvedProfile(User seller) {
        VendorProfile profile = vendorProfileRepository.findByUser_Email(sellerEmail).orElseGet(() -> {
            VendorProfile created = new VendorProfile();
            created.setUser(seller);
            created.setBusinessName("Demo Store");
            created.setPickupAddress("Demo Warehouse, MG Road, Bengaluru");
            return created;
        });
        profile.setStatus(VendorStatus.APPROVED);
        vendorProfileRepository.save(profile);
    }

    private Category createCategory(String title) {
        Category category = new Category();
        category.setTitle(title);
        category.setDescription(CATEGORIES.get(title));
        return categoryRepository.save(category);
    }
}
