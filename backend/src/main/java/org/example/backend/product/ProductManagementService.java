package org.example.backend.product;

import org.example.backend.shop.CurrentShop;
import org.example.backend.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Owner-only product catalog management. Validation is imperative here
 * rather than bean validation on the request DTOs, matching
 * StaffManagementService's style — this app has no @Valid/@ControllerAdvice
 * convention anywhere yet.
 */
@Service
public class ProductManagementService {

    private final ProductRepository productRepository;
    private final CurrentShop currentShop;
    private final ProductCostService productCostService;
    private final ProductPriceHistoryService priceHistoryService;

    public ProductManagementService(ProductRepository productRepository, CurrentShop currentShop,
                                    ProductCostService productCostService,
                                    ProductPriceHistoryService priceHistoryService) {
        this.priceHistoryService = priceHistoryService;
        this.productRepository = productRepository;
        this.currentShop = currentShop;
        this.productCostService = productCostService;
    }

    @Transactional
    public Product createProduct(String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel,
                                  BigDecimal cartonWeight) {
        return createProduct(name, unit, price, alertLevel, cartonWeight, null);
    }

    @Transactional
    public Product createProduct(String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel,
                                  BigDecimal cartonWeight, BigDecimal costPrice) {
        return createProduct(name, unit, price, alertLevel, cartonWeight, costPrice, null);
    }

    /** {@code changedBy} is who the price history records; the controller passes the signed-in owner. */
    @Transactional
    public Product createProduct(String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel,
                                  BigDecimal cartonWeight, BigDecimal costPrice, User changedBy) {
        return createProduct(name, unit, price, alertLevel, cartonWeight, costPrice, changedBy, null);
    }

    @Transactional
    public Product createProduct(String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel,
                                  BigDecimal cartonWeight, BigDecimal costPrice, User changedBy,
                                  ExpirySettings expiry) {
        validate(name, unit, price, alertLevel, cartonWeight);
        validate(expiry);
        if (productRepository.existsByShopAndNameIgnoreCase(currentShop.get(), name)) {
            throw new IllegalArgumentException("A product named \"" + name + "\" already exists");
        }
        Product product = new Product(currentShop.get(), name, unit, price, alertLevel);
        product.setCartonWeight(cartonWeight);
        apply(product, expiry);
        Product saved = productRepository.save(product);
        // A new product has no sales yet, so the first-cost fill finds nothing.
        productCostService.applyCost(saved, costPrice);
        priceHistoryService.recordIfChanged(saved, changedBy); // the product's starting point
        return saved;
    }

    @Transactional
    public Product updateProduct(Long id, String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel,
                                  BigDecimal cartonWeight) {
        return updateProduct(id, name, unit, price, alertLevel, cartonWeight, null);
    }

    /** A null {@code costPrice} leaves the cost unchanged; a cost can be changed but never cleared. */
    @Transactional
    public Product updateProduct(Long id, String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel,
                                  BigDecimal cartonWeight, BigDecimal costPrice) {
        return updateProduct(id, name, unit, price, alertLevel, cartonWeight, costPrice, null);
    }

    @Transactional
    public Product updateProduct(Long id, String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel,
                                  BigDecimal cartonWeight, BigDecimal costPrice, User changedBy) {
        return updateProduct(id, name, unit, price, alertLevel, cartonWeight, costPrice, changedBy, null);
    }

    /** A null {@code expiry} leaves both settings alone; null fields inside it clear them. */
    @Transactional
    public Product updateProduct(Long id, String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel,
                                  BigDecimal cartonWeight, BigDecimal costPrice, User changedBy,
                                  ExpirySettings expiry) {
        validate(name, unit, price, alertLevel, cartonWeight);
        validate(expiry);
        Product product = getProduct(id);
        if (productRepository.existsByShopAndNameIgnoreCaseAndIdNot(currentShop.get(), name, id)) {
            throw new IllegalArgumentException("A product named \"" + name + "\" already exists");
        }
        product.setName(name);
        product.setUnit(unit);
        product.setPrice(price);
        product.setAlertLevel(alertLevel);
        product.setCartonWeight(cartonWeight);
        apply(product, expiry);
        productCostService.applyCost(product, costPrice);
        priceHistoryService.recordIfChanged(product, changedBy);
        return product;
    }

    @Transactional
    public void deactivate(Long id) {
        getProduct(id).setActive(false);
    }

    public List<Product> listProducts() {
        return productRepository.findByShopOrderByName(currentShop.get());
    }

    private Product getProduct(Long id) {
        return productRepository.findByIdAndShop(id, currentShop.get())
                .orElseThrow(() -> new IllegalArgumentException("No product " + id));
    }

    private void apply(Product product, ExpirySettings expiry) {
        if (expiry != null) {
            product.setShelfLifeDays(expiry.shelfLifeDays());
            product.setExpiryWarningDays(expiry.warningDays());
        }
    }

    private void validate(ExpirySettings expiry) {
        if (expiry == null) {
            return;
        }
        if (expiry.shelfLifeDays() != null && (expiry.shelfLifeDays() < 1 || expiry.shelfLifeDays() > 3650)) {
            throw new IllegalArgumentException("Shelf life must be between 1 and 3650 days");
        }
        if (expiry.warningDays() != null && (expiry.warningDays() < 1 || expiry.warningDays() > 365)) {
            throw new IllegalArgumentException("Warning days must be between 1 and 365");
        }
    }

    public record ExpirySettings(Integer shelfLifeDays, Integer warningDays) {
    }

    private void validate(String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel,
                           BigDecimal cartonWeight) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Product name is required");
        }
        if (unit == null) {
            throw new IllegalArgumentException("Product unit is required");
        }
        if (price == null || price.signum() <= 0) {
            throw new IllegalArgumentException("Price must be greater than zero");
        }
        if (alertLevel == null || alertLevel.signum() < 0) {
            throw new IllegalArgumentException("Alert level cannot be negative");
        }
        if (cartonWeight != null && cartonWeight.signum() <= 0) {
            throw new IllegalArgumentException("Carton weight must be greater than zero when given");
        }
    }
}
