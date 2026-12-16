package org.example.backend.expiry;

import org.example.backend.notify.Notifier;
import org.example.backend.product.Product;
import org.example.backend.product.ProductRepository;
import org.example.backend.product.ProductUnit;
import org.example.backend.shop.CurrentShop;
import org.example.backend.shop.Shop;
import org.example.backend.shop.ShopRepository;
import org.example.backend.stock.ReceiveStockService;
import org.example.backend.user.User;
import org.example.backend.user.UserRepository;
import org.example.backend.user.UserRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * K2: the daily expiry text. The job covers every shop, including whatever is in the
 * dev database, so assertions look only at messages for the shops made here.
 */
@SpringBootTest
@Transactional
class ExpiryAlertJobIntegrationTest {

    @Autowired private CurrentShop currentShop;
    @Autowired private ShopRepository shopRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ReceiveStockService receiveStockService;
    @Autowired private ExpiryService expiryService;
    @Autowired private ExpiryAlertJob job;
    @Autowired private RecordingNotifier notifier;

    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);
    private Shop shop;
    private User owner;

    @BeforeEach
    void setUp() {
        shop = shopRepository.saveAndFlush(new Shop("Expiry Alert Shop A"));
        owner = userRepository.save(new User(shop, "Expiry Alert Owner A", UserRole.OWNER));
        currentShop.set(shop);
        notifier.sent.clear();
        notifier.failFor = null;
    }

    @AfterEach
    void clear() {
        currentShop.clear();
    }

    private void receive(Shop inShop, User by, String name, String quantity, LocalDate expiry) {
        currentShop.set(inShop);
        Product product = productRepository.save(new Product(inShop, name, ProductUnit.UNIT,
                new BigDecimal("5.00"), BigDecimal.ZERO));
        receiveStockService.receive(product.getId(), null, new BigDecimal(quantity), null, expiry, by);
        currentShop.clear(); // the job runs with no request, so no current shop
    }

    private List<String> textsTo(Shop to) {
        return notifier.sent.stream().filter(s -> s.shop().getId().equals(to.getId()))
                .map(Sent::message).toList();
    }

    private String day(LocalDate date) {
        return DateTimeFormatter.ofPattern("d MMM", Locale.US).format(date);
    }

    @Test
    void oneSummaryListsWhatIsDueAndEachEntryIsTextedOnce() {
        receive(shop, owner, "Alert Paste", "8", today.plusDays(5));
        receive(shop, owner, "Alert Oil", "2", today.minusDays(1));
        receive(shop, owner, "Alert Rice", "9", today.plusDays(90)); // not due

        job.sendDue();
        job.sendDue();

        assertThat(textsTo(shop)).containsExactly("FullShelf expiry: "
                + "Alert Oil about 2 units (expired " + day(today.minusDays(1)) + "), "
                + "Alert Paste about 8 units (expires " + day(today.plusDays(5)) + ").");
    }

    @Test
    void moreThanThreeAreCountedRatherThanNamed() {
        for (int i = 1; i <= 5; i++) {
            receive(shop, owner, "Alert Tin " + i, "1", today.plusDays(i));
        }
        job.sendDue();

        assertThat(textsTo(shop)).singleElement().asString().endsWith(", and 2 more.");
        assertThat(expiryService.notYetAlerted(shop)).isEmpty();
    }

    @Test
    void aFailedSendIsTriedAgain() {
        receive(shop, owner, "Alert Paste", "8", today.plusDays(5));
        notifier.failFor = shop.getId();
        job.sendDue();
        assertThat(expiryService.notYetAlerted(shop)).hasSize(1);

        notifier.failFor = null;
        job.sendDue();
        assertThat(textsTo(shop)).hasSize(2); // the failed attempt and the retry
        assertThat(expiryService.notYetAlerted(shop)).isEmpty();
    }

    @Test
    void changingTheDateArmsItAgain() {
        receive(shop, owner, "Alert Paste", "8", today.plusDays(5));
        job.sendDue();

        currentShop.set(shop);
        Long id = expiryService.list().get(0).id();
        expiryService.change(id, new BigDecimal("8"), today.plusDays(6));
        currentShop.clear();
        job.sendDue();

        assertThat(textsTo(shop)).hasSize(2);
    }

    @Test
    void eachShopIsToldOnlyAboutItsOwnStockAndOneFailureDoesNotStopTheOther() {
        Shop other = shopRepository.saveAndFlush(new Shop("Expiry Alert Shop B"));
        User otherOwner = userRepository.save(new User(other, "Expiry Alert Owner B", UserRole.OWNER));
        receive(shop, owner, "Alert Paste A", "8", today.plusDays(5));
        receive(other, otherOwner, "Alert Paste B", "3", today.plusDays(5));
        notifier.failFor = shop.getId();

        job.sendDue();

        assertThat(textsTo(other)).singleElement().asString().contains("Paste B").doesNotContain("Paste A");
        assertThat(expiryService.notYetAlerted(other)).isEmpty();
        assertThat(expiryService.notYetAlerted(shop)).hasSize(1);
    }

    @Test
    void aLockedShopIsSkippedAndTextedAfterItIsUnlocked() {
        receive(shop, owner, "Locked Paste", "8", today.plusDays(5));
        shop.setStatus(org.example.backend.shop.ShopStatus.OWNER_LOCKED);
        shopRepository.saveAndFlush(shop);

        job.sendDue();
        assertThat(textsTo(shop)).isEmpty();

        shop.setStatus(org.example.backend.shop.ShopStatus.ACTIVE);
        shopRepository.saveAndFlush(shop);
        job.sendDue();
        assertThat(textsTo(shop)).hasSize(1);
    }

    record Sent(Shop shop, String message) {
    }

    static class RecordingNotifier implements Notifier {
        final List<Sent> sent = new ArrayList<>();
        Long failFor;

        @Override
        public boolean send(Shop shop, String message) {
            sent.add(new Sent(shop, message));
            return !shop.getId().equals(failFor);
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        RecordingNotifier expiryRecordingNotifier() {
            return new RecordingNotifier();
        }
    }
}
