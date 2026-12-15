package org.example.backend.stock;

import org.example.backend.shop.CurrentShop;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.example.backend.shop.TestShops;
import org.example.backend.product.Product;
import org.example.backend.product.ProductRepository;
import org.example.backend.product.ProductUnit;
import org.example.backend.user.User;
import org.example.backend.user.UserRepository;
import org.example.backend.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs against the real Postgres configured via application.properties, like
 * OpeningStockIntegrationTest. Wrapped in @Transactional so nothing written
 * here is ever committed.
 */
@SpringBootTest
@Transactional
class ReceiveStockIntegrationTest {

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
    private ReceiveStockService receiveStockService;

    @Autowired
    private WriteOffService writeOffService;

    @Autowired
    private StockMovementRepository stockMovementRepository;

    /** A product sitting at -2: two units sold or lost with nothing ever received. */
    private Product productAtMinusTwo(User owner, String name) {
        Product product = productRepository.save(new Product(TestShops.ONE,
                name, ProductUnit.UNIT, new BigDecimal("5.00"), new BigDecimal("1.00")));
        writeOffService.writeOff(product.getId(), new BigDecimal("2"), "unkeyed", owner);
        return product;
    }

    private BigDecimal balanceOf(Product product) {
        return receiveStockService.listStatus().stream()
                .filter(s -> s.product().getId().equals(product.getId()))
                .findFirst().orElseThrow().currentBalance();
    }

    @Test
    void recordsAReceiptAndComputesAShortGap() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product chicken = productRepository.save(new Product(TestShops.ONE,
                "Receive Test Chicken", ProductUnit.KG, new BigDecimal("45.00"), new BigDecimal("10.00")));
        chicken.setCartonWeight(new BigDecimal("10.00"));
        productRepository.save(chicken);

        ReceiveStockService.ReceiveResult result =
                receiveStockService.receive(chicken.getId(), 10, new BigDecimal("97.60"), owner);

        assertThat(result.nominal()).isEqualByComparingTo("100.00");
        assertThat(result.gap()).isEqualByComparingTo("-2.40");

        assertThat(receiveStockService.listStatus())
                .filteredOn(s -> s.product().getId().equals(chicken.getId()))
                .singleElement()
                .satisfies(s -> assertThat(s.currentBalance()).isEqualByComparingTo("97.60"));
    }

    @Test
    void recordsAReceiptWithNoCartonCountAndNoGap() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product oil = productRepository.save(new Product(TestShops.ONE,
                "Receive Test Cooking Oil", ProductUnit.UNIT, new BigDecimal("25.00"), new BigDecimal("5.00")));

        ReceiveStockService.ReceiveResult result =
                receiveStockService.receive(oil.getId(), null, new BigDecimal("24"), owner);

        assertThat(result.nominal()).isNull();
        assertThat(result.gap()).isNull();
        assertThat(receiveStockService.listStatus())
                .filteredOn(s -> s.product().getId().equals(oil.getId()))
                .singleElement()
                .satisfies(s -> assertThat(s.currentBalance()).isEqualByComparingTo("24"));
    }

    @Test
    void skipsGapWhenProductHasNoCartonWeightSet() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product tinnedTomato = productRepository.save(new Product(TestShops.ONE,
                "Receive Test Tinned Tomato", ProductUnit.UNIT, new BigDecimal("8.00"), new BigDecimal("15.00")));

        ReceiveStockService.ReceiveResult result =
                receiveStockService.receive(tinnedTomato.getId(), 5, new BigDecimal("60"), owner);

        assertThat(result.nominal()).isNull();
        assertThat(result.gap()).isNull();
    }

    @Test
    void allowsReceivingTheSameProductMultipleTimes() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product chicken = productRepository.save(new Product(TestShops.ONE,
                "Receive Test Chicken", ProductUnit.KG, new BigDecimal("45.00"), new BigDecimal("10.00")));

        receiveStockService.receive(chicken.getId(), null, new BigDecimal("50.00"), owner);
        receiveStockService.receive(chicken.getId(), null, new BigDecimal("20.00"), owner);

        assertThat(receiveStockService.listStatus())
                .filteredOn(s -> s.product().getId().equals(chicken.getId()))
                .singleElement()
                .satisfies(s -> assertThat(s.currentBalance()).isEqualByComparingTo("70.00"));
    }

    @Test
    void rejectsAZeroOrNegativeActualQuantity() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product chicken = productRepository.save(new Product(TestShops.ONE,
                "Receive Test Chicken", ProductUnit.KG, new BigDecimal("45.00"), new BigDecimal("10.00")));

        assertThatThrownBy(() -> receiveStockService.receive(chicken.getId(), null, BigDecimal.ZERO, owner))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> receiveStockService.receive(chicken.getId(), null, new BigDecimal("-5"), owner))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMoreThanTwoDecimalPlaces() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product chicken = productRepository.save(new Product(TestShops.ONE,
                "Receive Test Chicken", ProductUnit.KG, new BigDecimal("45.00"), new BigDecimal("10.00")));

        assertThatThrownBy(() -> receiveStockService.receive(chicken.getId(), null, new BigDecimal("1.234"), owner))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2 decimal places");
    }

    @Test
    void rejectsAZeroOrNegativeCartonCount() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product chicken = productRepository.save(new Product(TestShops.ONE,
                "Receive Test Chicken", ProductUnit.KG, new BigDecimal("45.00"), new BigDecimal("10.00")));

        assertThatThrownBy(() -> receiveStockService.receive(chicken.getId(), 0, new BigDecimal("10"), owner))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> receiveStockService.receive(chicken.getId(), -1, new BigDecimal("10"), owner))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsAnInactiveProduct() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product discontinued = productRepository.save(new Product(TestShops.ONE,
                "Receive Test Discontinued", ProductUnit.UNIT, new BigDecimal("5.00"), new BigDecimal("2.00")));
        discontinued.setActive(false);
        productRepository.save(discontinued);

        assertThatThrownBy(() -> receiveStockService.receive(discontinued.getId(), null, new BigDecimal("10"), owner))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not active");
    }

    @Test
    void clearingANegativeFirstLeavesTheBalanceEqualToTheDelivery() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product tin = productAtMinusTwo(owner, "Receive Test Negative Tin");

        ReceiveStockService.ReceiveResult result = receiveStockService.receive(
                tin.getId(), null, new BigDecimal("10"), null, null, true, owner);

        assertThat(result.adjustment()).isEqualByComparingTo("2");
        assertThat(balanceOf(tin)).isEqualByComparingTo("10");
        assertThat(stockMovementRepository.findByProductIdAndType(tin.getId(), StockMovementType.COUNT_ADJUST))
                .singleElement()
                .satisfies(m -> {
                    assertThat(m.getQuantity()).isEqualByComparingTo("2");
                    assertThat(m.getPerformedBy().getId()).isEqualTo(owner.getId());
                    assertThat(m.getNote()).contains("-2");
                });
    }

    @Test
    void keepingTheNegativeStaysAsBefore() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product tin = productAtMinusTwo(owner, "Receive Test Kept Tin");

        ReceiveStockService.ReceiveResult result =
                receiveStockService.receive(tin.getId(), null, new BigDecimal("10"), owner);

        assertThat(result.adjustment()).isNull();
        assertThat(balanceOf(tin)).isEqualByComparingTo("8");
        assertThat(stockMovementRepository.findByProductIdAndType(tin.getId(), StockMovementType.COUNT_ADJUST))
                .isEmpty();
    }

    @Test
    void theFlagDoesNothingWhenTheBalanceIsNotNegative() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product tin = productRepository.save(new Product(TestShops.ONE,
                "Receive Test Positive Tin", ProductUnit.UNIT, new BigDecimal("5.00"), new BigDecimal("1.00")));
        receiveStockService.receive(tin.getId(), null, new BigDecimal("4"), owner);

        ReceiveStockService.ReceiveResult result = receiveStockService.receive(
                tin.getId(), null, new BigDecimal("10"), null, null, true, owner);

        assertThat(result.adjustment()).isNull();
        assertThat(balanceOf(tin)).isEqualByComparingTo("14");
        assertThat(stockMovementRepository.findByProductIdAndType(tin.getId(), StockMovementType.COUNT_ADJUST))
                .isEmpty();
    }

    @Test
    void aRejectedDeliveryLeavesNoAdjustmentBehind() {
        User owner = userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));
        Product tin = productAtMinusTwo(owner, "Receive Test Rejected Tin");

        assertThatThrownBy(() -> receiveStockService.receive(
                tin.getId(), null, new BigDecimal("0"), null, null, true, owner))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(balanceOf(tin)).isEqualByComparingTo("-2");
        assertThat(stockMovementRepository.findByProductIdAndType(tin.getId(), StockMovementType.COUNT_ADJUST))
                .isEmpty();
    }
}
