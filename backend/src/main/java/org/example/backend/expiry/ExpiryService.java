package org.example.backend.expiry;

import org.example.backend.product.Product;
import org.example.backend.product.ProductRepository;
import org.example.backend.shop.CurrentShop;
import org.example.backend.shop.Shop;
import org.example.backend.stock.StockMovement;
import org.example.backend.stock.StockMovementRepository;
import org.example.backend.user.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Owner-only expiry dates (expiry-scope.md). Stores what the owner typed; how much of
 * each batch is left is worked out on read by ExpiryEstimator and never stored.
 */
@Service
public class ExpiryService {

    public static final int DEFAULT_WARNING_DAYS = 30;

    private final ExpiryBatchRepository batchRepository;
    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;
    private final CurrentShop currentShop;

    public ExpiryService(ExpiryBatchRepository batchRepository, ProductRepository productRepository,
                         StockMovementRepository stockMovementRepository, CurrentShop currentShop) {
        this.batchRepository = batchRepository;
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.currentShop = currentShop;
    }

    /** Dates a delivery or an opening balance, inside that write's own transaction. */
    @Transactional
    public void addForMovement(StockMovement movement, LocalDate expiryDate, User owner) {
        validateDate(expiryDate);
        batchRepository.save(new ExpiryBatch(movement.getProduct(), movement.getQuantity(), expiryDate,
                movement, owner));
    }

    /** Dates stock already on the shelf. A null quantity means all of it. */
    @Transactional
    public void add(Long productId, BigDecimal quantity, LocalDate expiryDate, User owner) {
        Product product = productRepository.findByIdAndShop(productId, currentShop.get())
                .filter(Product::isActive)
                .orElseThrow(() -> new IllegalArgumentException("No product " + productId));
        if (quantity == null) {
            quantity = stockMovementRepository.sumQuantityByProductId(productId).orElse(BigDecimal.ZERO);
            if (quantity.signum() <= 0) {
                throw new IllegalArgumentException("There is no stock of \"" + product.getName() + "\" to date");
            }
        }
        validateQuantity(quantity);
        validateDate(expiryDate);
        batchRepository.save(new ExpiryBatch(product, quantity, expiryDate, null, owner));
    }

    @Transactional
    public void change(Long id, BigDecimal quantity, LocalDate expiryDate) {
        ExpiryBatch batch = find(id);
        validateQuantity(quantity);
        validateDate(expiryDate);
        batch.change(quantity, expiryDate);
    }

    @Transactional
    public void remove(Long id, User owner) {
        find(id).remove(owner);
    }

    /** Every batch still on record for an active product, soonest first. */
    @Transactional(readOnly = true)
    public List<BatchView> list() {
        return list(currentShop.get());
    }

    // Takes the shop so the daily job, which has no request, can use it.
    private List<BatchView> list(Shop shop) {
        List<ExpiryBatch> all = batchRepository.findAllForShop(shop);
        Map<Product, List<ExpiryBatch>> byProduct = all.stream()
                .filter(b -> b.getProduct().isActive())
                .collect(Collectors.groupingBy(ExpiryBatch::getProduct));
        if (byProduct.isEmpty()) {
            return List.of();
        }
        Map<Long, List<ExpiryEstimator.Movement>> ledgers = stockMovementRepository
                .findLedger(shop, byProduct.keySet().stream().map(Product::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(row -> (Long) row[0], Collectors.mapping(
                        row -> new ExpiryEstimator.Movement((Long) row[1], (BigDecimal) row[2],
                                (org.example.backend.stock.StockMovementType) row[3], (java.time.Instant) row[4],
                                (Long) row[5]),
                        Collectors.toList())));

        LocalDate today = today();
        List<BatchView> views = new ArrayList<>();
        byProduct.forEach((product, batches) -> {
            List<ExpiryEstimator.Movement> ledger = ledgers.getOrDefault(product.getId(), List.of());
            Set<Long> undone = ExpiryEstimator.undone(ledger);
            Set<Long> dated = batches.stream()
                    .filter(b -> b.getMovement() != null)
                    .map(b -> b.getMovement().getId())
                    .collect(Collectors.toSet());
            // A reversed delivery never happened, so neither did its date.
            List<ExpiryBatch> live = batches.stream()
                    .filter(b -> b.getRemovedAt() == null)
                    .filter(b -> b.getMovement() == null || !undone.contains(b.getMovement().getId()))
                    .toList();
            Map<Long, BigDecimal> left = ExpiryEstimator.remaining(ledger, live.stream()
                    .map(b -> new ExpiryEstimator.Batch(b.getId(), b.getQuantity(), b.getExpiryDate(),
                            b.getMovement() == null ? null : b.getMovement().getId(), b.getCreatedAt()))
                    .toList(), dated);
            int warningDays = product.getExpiryWarningDays() == null
                    ? DEFAULT_WARNING_DAYS : product.getExpiryWarningDays();
            for (ExpiryBatch batch : live) {
                long daysLeft = ChronoUnit.DAYS.between(today, batch.getExpiryDate());
                // On the date itself it is still "soon"; expired starts the day after.
                ExpiryStatus status = daysLeft < 0 ? ExpiryStatus.EXPIRED
                        : daysLeft <= warningDays ? ExpiryStatus.SOON : ExpiryStatus.LATER;
                views.add(new BatchView(batch.getId(), product.getId(), product.getName(), product.getUnit().name(),
                        batch.getQuantity(), left.get(batch.getId()), batch.getExpiryDate(), daysLeft, status));
            }
        });
        views.sort(Comparator.comparing(BatchView::expiryDate).thenComparing(BatchView::productName)
                .thenComparing(BatchView::id));
        return views;
    }

    /** What needs attention: expired or inside its warning window, with some probably left. */
    @Transactional(readOnly = true)
    public List<BatchView> needingAttention() {
        return attention(list(currentShop.get()));
    }

    /** What needs attention in this shop and has not been texted about yet. */
    @Transactional(readOnly = true)
    public List<BatchView> notYetAlerted(Shop shop) {
        Set<Long> alerted = batchRepository.findAllForShop(shop).stream()
                .filter(b -> b.getAlertedAt() != null)
                .map(ExpiryBatch::getId)
                .collect(Collectors.toSet());
        return attention(list(shop)).stream().filter(b -> !alerted.contains(b.id())).toList();
    }

    @Transactional
    public void markAlerted(List<Long> ids) {
        batchRepository.findAllById(ids).forEach(ExpiryBatch::markAlerted);
    }

    private static List<BatchView> attention(List<BatchView> batches) {
        return batches.stream()
                .filter(b -> b.status() != ExpiryStatus.LATER && b.remaining().signum() > 0)
                .toList();
    }

    private ExpiryBatch find(Long id) {
        return batchRepository.findByIdAndShopAndRemovedAtIsNull(id, currentShop.get())
                .orElseThrow(() -> new IllegalArgumentException("No expiry entry " + id));
    }

    private void validateQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero");
        }
        if (quantity.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Quantity can have at most 2 decimal places");
        }
    }

    // Past dates are allowed (already-expired stock on the shelf); this only catches a mistyped year.
    private void validateDate(LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("Expiry date is required");
        }
        if (date.isBefore(today().minusYears(5)) || date.isAfter(today().plusYears(20))) {
            throw new IllegalArgumentException("Check the year of the expiry date");
        }
    }

    // Same UTC "today" as everywhere (Ghana only).
    private static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    public enum ExpiryStatus {
        EXPIRED, SOON, LATER
    }

    public record BatchView(Long id, Long productId, String productName, String unit, BigDecimal quantity,
                            BigDecimal remaining, LocalDate expiryDate, long daysLeft, ExpiryStatus status) {
    }
}
