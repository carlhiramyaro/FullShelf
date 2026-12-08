package org.example.backend.stock;

import org.example.backend.expiry.ExpiryService;
import org.example.backend.product.Product;
import org.example.backend.product.ProductCostService;
import org.example.backend.product.ProductPriceHistoryService;
import org.example.backend.product.ProductRepository;
import org.example.backend.shop.CurrentShop;
import org.example.backend.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Owner-only, per-delivery entry of actual received stock. Unlike opening
 * stock, this is deliberately repeatable — a product can be received any
 * number of times, so there is no "already done" guard. The write itself is
 * a plain StockMovementType.RECEIVED row via StockMovementService.record;
 * this service adds validation and the nominal-vs-actual gap mvp.md asks for
 * (e.g. "10 cartons × 10 kg against 97.6 kg actual, which is 2.4 kg short").
 */
@Service
public class ReceiveStockService {

    private final ProductRepository productRepository;
    private final StockMovementService stockMovementService;
    private final StockBalanceService stockBalanceService;
    private final CurrentShop currentShop;
    private final ProductCostService productCostService;
    private final ProductPriceHistoryService priceHistoryService;

    private final ExpiryService expiryService;

    public ReceiveStockService(ProductRepository productRepository,
                                StockMovementService stockMovementService,
                                StockBalanceService stockBalanceService,
                                CurrentShop currentShop,
                                ProductCostService productCostService,
                                ProductPriceHistoryService priceHistoryService,
                                ExpiryService expiryService) {
        this.expiryService = expiryService;
        this.priceHistoryService = priceHistoryService;
        this.productCostService = productCostService;
        this.productRepository = productRepository;
        this.stockMovementService = stockMovementService;
        this.stockBalanceService = stockBalanceService;
        this.currentShop = currentShop;
    }

    public List<ProductReceiveStatus> listStatus() {
        Map<Long, BigDecimal> balances = stockBalanceService.currentBalances(currentShop.get());
        return productRepository.findByShopOrderByName(currentShop.get()).stream()
                .filter(Product::isActive)
                .map(product -> new ProductReceiveStatus(product,
                        balances.getOrDefault(product.getId(), BigDecimal.ZERO)))
                .toList();
    }

    @Transactional
    public ReceiveResult receive(Long productId, Integer cartonCount, BigDecimal actualQuantity, User owner) {
        return receive(productId, cartonCount, actualQuantity, null, owner);
    }

    /**
     * {@code costPerUnit} is optional, per kg or per unit (the unit the product is sold in).
     * When given it becomes the product's cost ("latest cost wins"); the validation, the
     * no-clearing rule and the first-cost fill all live in ProductCostService.
     */
    @Transactional
    public ReceiveResult receive(Long productId, Integer cartonCount, BigDecimal actualQuantity,
                                 BigDecimal costPerUnit, User owner) {
        return receive(productId, cartonCount, actualQuantity, costPerUnit, null, owner);
    }

    /** {@code expiryDate} is optional; a bad one rolls the whole delivery back. */
    @Transactional
    public ReceiveResult receive(Long productId, Integer cartonCount, BigDecimal actualQuantity,
                                 BigDecimal costPerUnit, LocalDate expiryDate, User owner) {
        Product product = getProduct(productId);
        validateActualQuantity(product, actualQuantity);
        validateCartonCount(product, cartonCount);
        productCostService.applyCost(product, costPerUnit);
        priceHistoryService.recordIfChanged(product, owner);

        BigDecimal nominal = null;
        BigDecimal gap = null;
        if (cartonCount != null && product.getCartonWeight() != null) {
            nominal = product.getCartonWeight().multiply(BigDecimal.valueOf(cartonCount));
            gap = actualQuantity.subtract(nominal);
        }

        StockMovement movement = stockMovementService.record(
                product, actualQuantity, StockMovementType.RECEIVED, owner, null, buildNote(cartonCount, nominal, gap));
        if (expiryDate != null) {
            expiryService.addForMovement(movement, expiryDate, owner);
        }

        return new ReceiveResult(movement, nominal, gap);
    }

    private Product getProduct(Long id) {
        Product product = productRepository.findByIdAndShop(id, currentShop.get())
                .orElseThrow(() -> new IllegalArgumentException("No product " + id));
        if (!product.isActive()) {
            throw new IllegalArgumentException("\"" + product.getName() + "\" is not active");
        }
        return product;
    }

    private void validateActualQuantity(Product product, BigDecimal actualQuantity) {
        if (actualQuantity == null || actualQuantity.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Actual quantity for \"" + product.getName() + "\" must be greater than zero");
        }
        if (actualQuantity.scale() > 2) {
            throw new IllegalArgumentException(
                    "Actual quantity for \"" + product.getName() + "\" can have at most 2 decimal places");
        }
    }

    private void validateCartonCount(Product product, Integer cartonCount) {
        if (cartonCount != null && cartonCount <= 0) {
            throw new IllegalArgumentException(
                    "Carton count for \"" + product.getName() + "\" must be greater than zero");
        }
    }

    private String buildNote(Integer cartonCount, BigDecimal nominal, BigDecimal gap) {
        if (cartonCount == null) {
            return null;
        }
        if (nominal == null) {
            return cartonCount + " carton(s) — no carton weight set for this product, gap not calculated";
        }
        return cartonCount + " carton(s), nominal " + nominal + ", gap " + gap;
    }

    public record ProductReceiveStatus(Product product, BigDecimal currentBalance) {
    }

    public record ReceiveResult(StockMovement movement, BigDecimal nominal, BigDecimal gap) {
    }
}
