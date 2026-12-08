package org.example.backend.expiry;

import org.example.backend.stock.StockMovementType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How much of each batch of ONE product is probably still on the shelf. The ledger
 * knows totals, not which delivery a sale came from, so this assumes the stock that
 * expires soonest sells first. A batch's remaining is the smallest of:
 * <ol>
 * <li>its own quantity;</li>
 * <li>what is on hand once later-expiring batches, and undated deliveries that came
 *     after it, have taken their share;</li>
 * <li>the lowest the stock has been since it arrived. Without this, a sold-out batch
 *     would come back when new stock raised the total.</li>
 * </ol>
 */
final class ExpiryEstimator {

    record Movement(Long id, BigDecimal quantity, StockMovementType type, Instant createdAt, Long reversesId) {
    }

    record Batch(Long id, BigDecimal quantity, LocalDate expiryDate, Long movementId, Instant createdAt) {
    }

    private ExpiryEstimator() {
    }

    /** Movements the ledger has since undone, and the rows that undid them. */
    static Set<Long> undone(List<Movement> movements) {
        Set<Long> ids = new HashSet<>();
        for (Movement m : movements) {
            if (m.reversesId() != null) {
                ids.add(m.id());
                ids.add(m.reversesId());
            }
        }
        return ids;
    }

    /**
     * Remaining quantity by batch id. {@code movements} are the product's whole ledger,
     * oldest first. {@code live} are the batches to estimate (not removed, delivery not
     * reversed); {@code datedMovementIds} are deliveries that have ever had a date.
     */
    static Map<Long, BigDecimal> remaining(List<Movement> movements, List<Batch> live, Set<Long> datedMovementIds) {
        // A voided sale or reversed entry nets to zero, so leave both rows out: otherwise a
        // mistyped sale would look like the shelf had really run down.
        Set<Long> undone = undone(movements);
        List<Movement> real = movements.stream().filter(m -> !undone.contains(m.id())).toList();
        BigDecimal onHand = real.stream().map(Movement::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<Batch> latestFirst = new ArrayList<>(live);
        latestFirst.sort(Comparator.comparing(Batch::expiryDate).thenComparing(Batch::id).reversed());

        Map<Long, Instant> movementTimes = new HashMap<>();
        movements.forEach(m -> movementTimes.put(m.id(), m.createdAt()));

        Map<Long, BigDecimal> result = new HashMap<>();
        BigDecimal claimedByLater = BigDecimal.ZERO;
        for (Batch batch : latestFirst) {
            Instant arrived = batch.movementId() == null
                    ? batch.createdAt()
                    : movementTimes.getOrDefault(batch.movementId(), batch.createdAt());

            BigDecimal running = BigDecimal.ZERO;
            BigDecimal atArrival = BigDecimal.ZERO;
            BigDecimal lowestSince = null;
            BigDecimal undatedSince = BigDecimal.ZERO;
            for (Movement m : real) {
                running = running.add(m.quantity());
                if (!m.createdAt().isAfter(arrived)) {
                    atArrival = running;
                    continue;
                }
                lowestSince = lowestSince == null ? running : lowestSince.min(running);
                if (m.type() == StockMovementType.RECEIVED && !datedMovementIds.contains(m.id())) {
                    undatedSince = undatedSince.add(m.quantity());
                }
            }
            lowestSince = lowestSince == null ? atArrival : lowestSince.min(atArrival);

            BigDecimal left = batch.quantity()
                    .min(onHand.subtract(claimedByLater).subtract(undatedSince))
                    .min(lowestSince)
                    .max(BigDecimal.ZERO);
            result.put(batch.id(), left);
            claimedByLater = claimedByLater.add(left);
        }
        return result;
    }
}
