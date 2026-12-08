package org.example.backend.stock;

import org.example.backend.expiry.ExpiryService;
import org.example.backend.product.Product;
import org.example.backend.product.ProductRepository;
import org.example.backend.shop.CurrentShop;
import org.example.backend.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Owner-only, go-live-only entry of each product's starting balance.
 * Opening stock is a plain StockMovementType.OPENING row, so the write
 * itself is just StockMovementService.record — this service adds the two
 * things that primitive doesn't have on its own: validating every line of a
 * batch before writing any of them, and refusing a second OPENING entry for
 * a product that still has one standing. A mistyped opening figure is fixed
 * by Reverse Entry (which negates the original), not by re-submitting this
 * form — see docs/decisions.md.
 */
@Service
public class OpeningStockService {

    private final ProductRepository productRepository;
    private final StockMovementService stockMovementService;
    private final StockBalanceService stockBalanceService;
    private final CurrentShop currentShop;

    private final ExpiryService expiryService;

    public OpeningStockService(ProductRepository productRepository,
                                StockMovementService stockMovementService,
                                StockBalanceService stockBalanceService,
                                CurrentShop currentShop,
                                ExpiryService expiryService) {
        this.expiryService = expiryService;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.stockBalanceService = stockBalanceService;
        this.currentShop = currentShop;
    }

    public List<ProductOpeningStatus> listStatus() {
        Map<Long, BigDecimal> balances = stockBalanceService.currentBalances(currentShop.get());
        Map<Long, Long> openingCounts = unreversedOpeningCounts();
        return productRepository.findByShopOrderByName(currentShop.get()).stream()
                .filter(Product::isActive)
                .map(product -> new ProductOpeningStatus(product, openingCounts.containsKey(product.getId()),
                        balances.getOrDefault(product.getId(), BigDecimal.ZERO)))
                .toList();
    }

    @Transactional
    public void recordOpeningBalances(Map<Long, BigDecimal> quantitiesByProductId, User owner) {
        recordOpeningBalances(quantitiesByProductId, Map.of(), owner);
    }

    /** {@code expiryByProductId} holds a date for the lines that have one. */
    @Transactional
    public void recordOpeningBalances(Map<Long, BigDecimal> quantitiesByProductId,
                                      Map<Long, LocalDate> expiryByProductId, User owner) {
        Map<Long, Product> products = quantitiesByProductId.keySet().stream()
                .collect(Collectors.toMap(id -> id, this::getProduct));

        // One grouped query for the whole batch, not one lookup per line.
        Map<Long, Long> openingCounts = unreversedOpeningCounts();

        // Validate every line before writing any of them, so a bad line in
        // the batch never leaves some products opened and others not.
        quantitiesByProductId.forEach((productId, quantity) -> {
            Product product = products.get(productId);
            validateQuantity(product, quantity);
            if (openingCounts.containsKey(productId)) {
                throw new IllegalArgumentException("Opening stock has already been set for \"" + product.getName()
                        + "\" — use Reverse entry to correct it");
            }
            if (expiryByProductId.containsKey(productId) && quantity.signum() == 0) {
                throw new IllegalArgumentException(
                        "\"" + product.getName() + "\" has an expiry date but no stock");
            }
        });

        quantitiesByProductId.forEach((productId, quantity) -> {
            StockMovement movement = stockMovementService.record(
                    products.get(productId), quantity, StockMovementType.OPENING, owner, null, null);
            LocalDate expiryDate = expiryByProductId.get(productId);
            if (expiryDate != null) {
                expiryService.addForMovement(movement, expiryDate, owner);
            }
        });
    }

    /** Products in the caller's shop that still have an OPENING row with no reversal pointing at it. */
    private Map<Long, Long> unreversedOpeningCounts() {
        return stockBalanceService.unreversedCounts(currentShop.get(), EnumSet.of(StockMovementType.OPENING));
    }

    private Product getProduct(Long id) {
        return productRepository.findByIdAndShop(id, currentShop.get())
                .orElseThrow(() -> new IllegalArgumentException("No product " + id));
    }

    private void validateQuantity(Product product, BigDecimal quantity) {
        if (quantity == null || quantity.signum() < 0) {
            throw new IllegalArgumentException(
                    "Opening quantity for \"" + product.getName() + "\" cannot be negative");
        }
        if (quantity.scale() > 2) {
            throw new IllegalArgumentException(
                    "Opening quantity for \"" + product.getName() + "\" can have at most 2 decimal places");
        }
    }

    public record ProductOpeningStatus(Product product, boolean alreadySet, BigDecimal currentBalance) {
    }
}
