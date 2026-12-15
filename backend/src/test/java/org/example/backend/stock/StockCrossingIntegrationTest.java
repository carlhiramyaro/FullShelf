package org.example.backend.stock;

import org.example.backend.shop.CurrentShop;
import org.example.backend.shop.Shop;
import org.example.backend.shop.ShopRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.example.backend.shop.TestShops;
import org.example.backend.notify.Notifier;
import org.example.backend.product.Product;
import org.example.backend.product.ProductRepository;
import org.example.backend.product.ProductUnit;
import org.example.backend.user.User;
import org.example.backend.user.UserRepository;
import org.example.backend.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs against the real Postgres configured via application.properties, like
 * every other stock integration test. Wrapped in @Transactional so nothing
 * written here is ever committed — which is also why StockCrossingListener
 * is a plain synchronous @EventListener rather than an AFTER_COMMIT one: an
 * AFTER_COMMIT listener would never fire under this rollback.
 *
 * Notifier calls leave no row in the DB to assert against (unlike everything
 * else in this app), so this test swaps in a small recording Notifier double
 * instead of reaching for a mocking framework this repo doesn't otherwise use.
 */
@SpringBootTest
@Transactional
class StockCrossingIntegrationTest {

    @Autowired
    private CurrentShop currentShop;

    @BeforeEach
    void setCurrentShop() {
        currentShop.set(TestShops.ONE);
    }

    @AfterEach
    void clearCurrentShop() {
        currentShop.clear();
    }

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private WriteOffService writeOffService;

    @Autowired
    private ReceiveStockService receiveStockService;

    @Autowired
    private RecordingNotifier notifier;

    @Autowired
    private ShopRepository shopRepository;

    @Test
    void sameProductNameInTwoShopsAlertsEachShopSeparately() {
        Shop two = shopRepository.saveAndFlush(new Shop("Crossing Shop Two"));
        User ownerOne = userRepository.save(new User(TestShops.ONE, "Crossing Owner One", UserRole.OWNER));
        User ownerTwo = userRepository.save(new User(two, "Crossing Owner Two", UserRole.OWNER));
        Product inOne = productRepository.save(new Product(TestShops.ONE,
                "Crossing Shared Name", ProductUnit.UNIT, new BigDecimal("8.00"), new BigDecimal("10.00")));
        Product inTwo = productRepository.save(new Product(two,
                "Crossing Shared Name", ProductUnit.UNIT, new BigDecimal("8.00"), new BigDecimal("10.00")));
        receiveStockService.receive(inOne.getId(), null, new BigDecimal("20"), ownerOne);
        currentShop.set(two);
        receiveStockService.receive(inTwo.getId(), null, new BigDecimal("20"), ownerTwo);
        notifier.messages.clear();
        notifier.shops.clear();

        writeOffService.writeOff(inTwo.getId(), new BigDecimal("15"), "damaged", ownerTwo);

        assertThat(notifier.shops).extracting(Shop::getId).containsExactly(two.getId());
        currentShop.set(TestShops.ONE);
        writeOffService.writeOff(inOne.getId(), new BigDecimal("15"), "damaged", ownerOne);
        assertThat(notifier.shops).extracting(Shop::getId).containsExactly(two.getId(), TestShops.ONE.getId());
    }

    @Test
    void firesOnceWhenBalanceCrossesBelowAlertLevelAndNotAgainWhileStillBelow() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product chicken = productRepository.save(new Product(TestShops.ONE,
                "Crossing Test Chicken", ProductUnit.KG, new BigDecimal("45.00"), new BigDecimal("10.00")));
        receiveStockService.receive(chicken.getId(), null, new BigDecimal("20.00"), owner);
        notifier.messages.clear();

        writeOffService.writeOff(chicken.getId(), new BigDecimal("12.00"), "spoilage", owner);
        assertThat(notifier.messages).hasSize(1);
        assertThat(notifier.messages.get(0)).contains("Crossing Test Chicken");

        writeOffService.writeOff(chicken.getId(), new BigDecimal("1.00"), "spoilage", owner);
        assertThat(notifier.messages).hasSize(1);
    }

    @Test
    void doesNotFireWhileBalanceStaysAboveAlertLevel() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product oil = productRepository.save(new Product(TestShops.ONE,
                "Crossing Test Oil", ProductUnit.UNIT, new BigDecimal("25.00"), new BigDecimal("5.00")));
        receiveStockService.receive(oil.getId(), null, new BigDecimal("20"), owner);
        notifier.messages.clear();

        writeOffService.writeOff(oil.getId(), new BigDecimal("2"), "damaged", owner);

        assertThat(notifier.messages).isEmpty();
    }

    @Test
    void receivingResetsSoALaterCrossingFiresAgain() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product tinnedTomato = productRepository.save(new Product(TestShops.ONE,
                "Crossing Test Tinned Tomato", ProductUnit.UNIT, new BigDecimal("8.00"), new BigDecimal("10.00")));
        receiveStockService.receive(tinnedTomato.getId(), null, new BigDecimal("20"), owner);
        notifier.messages.clear();

        writeOffService.writeOff(tinnedTomato.getId(), new BigDecimal("15"), "damaged", owner);
        assertThat(notifier.messages).hasSize(1);

        receiveStockService.receive(tinnedTomato.getId(), null, new BigDecimal("1"), owner);
        writeOffService.writeOff(tinnedTomato.getId(), new BigDecimal("1"), "damaged", owner);

        assertThat(notifier.messages).hasSize(2);
    }

    @Test
    void clearingANegativeBeforeADeliveryTextsNothing() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product tin = productRepository.save(new Product(TestShops.ONE,
                "Crossing Test Cleared Tin", ProductUnit.UNIT, new BigDecimal("8.00"), new BigDecimal("10.00")));
        writeOffService.writeOff(tin.getId(), new BigDecimal("2"), "unkeyed", owner);
        // The write-off itself crossed below the level and was texted; start counting from here.
        notifier.messages.clear();

        // -2 to 0 is still "low", but the delivery follows in the same save, so no text.
        receiveStockService.receive(tin.getId(), null, new BigDecimal("30"), null, null, true, owner);

        assertThat(notifier.messages).isEmpty();
    }

    @TestConfiguration
    static class RecordingNotifierConfig {

        @Bean
        @Primary
        RecordingNotifier recordingNotifier() {
            return new RecordingNotifier();
        }
    }

    static class RecordingNotifier implements Notifier {

        final List<String> messages = new ArrayList<>();
        final List<Shop> shops = new ArrayList<>();

        @Override
        public boolean send(Shop shop, String message) {
            shops.add(shop);
            messages.add(message);
            return true;
        }
    }
}
