package org.example.backend.expiry;

import org.example.backend.notify.Notifier;
import org.example.backend.shop.Shop;
import org.example.backend.shop.ShopRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The daily expiry text. A date arriving writes nothing to the ledger, so unlike
 * the low-stock alert there is no event to react to and a clock has to ask.
 * One summary per shop; an entry is marked only once the send succeeded, so a
 * failure is picked up the next day. Deliberately not one big transaction: the
 * SMS call is slow and must not hold a database connection.
 */
@Component
public class ExpiryAlertJob {

    private static final Logger log = LoggerFactory.getLogger(ExpiryAlertJob.class);
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.US);
    // Keeps the text short; the rest are counted and listed in the app.
    private static final int NAMED = 3;

    private final ShopRepository shopRepository;
    private final ExpiryService expiryService;
    private final Notifier notifier;

    public ExpiryAlertJob(ShopRepository shopRepository, ExpiryService expiryService, Notifier notifier) {
        this.shopRepository = shopRepository;
        this.expiryService = expiryService;
        this.notifier = notifier;
    }

    @Scheduled(cron = "${app.expiry-alert-cron}", zone = "UTC")
    public void sendDue() {
        for (Shop shop : shopRepository.findAll()) {
            if (shop.getStatus().blocksSms()) {
                continue;
            }
            try {
                sendFor(shop);
            } catch (Exception ex) {
                // One shop's problem must not stop the others' texts.
                log.error("Expiry alert failed for shop {}", shop.getName(), ex);
            }
        }
    }

    private void sendFor(Shop shop) {
        List<ExpiryService.BatchView> due = expiryService.notYetAlerted(shop);
        if (!due.isEmpty() && notifier.send(shop, message(due))) {
            expiryService.markAlerted(due.stream().map(ExpiryService.BatchView::id).toList());
        }
    }

    static String message(List<ExpiryService.BatchView> due) {
        String named = due.stream().limit(NAMED).map(ExpiryAlertJob::describe).collect(Collectors.joining(", "));
        String more = due.size() > NAMED ? ", and " + (due.size() - NAMED) + " more" : "";
        return "FullShelf expiry: " + named + more + ".";
    }

    private static String describe(ExpiryService.BatchView batch) {
        String quantity = batch.remaining().stripTrailingZeros().toPlainString();
        String unit = batch.unit().equals("KG") ? "kg" : "units";
        String when = batch.status() == ExpiryService.ExpiryStatus.EXPIRED ? "expired " : "expires ";
        return batch.productName() + " about " + quantity + " " + unit + " (" + when
                + DAY_MONTH.format(batch.expiryDate()) + ")";
    }
}
