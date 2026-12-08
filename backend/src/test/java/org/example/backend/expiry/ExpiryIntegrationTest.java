package org.example.backend.expiry;

import org.example.backend.dashboard.DashboardService;
import org.example.backend.product.Product;
import org.example.backend.product.ProductManagementService;
import org.example.backend.product.ProductRepository;
import org.example.backend.product.ProductUnit;
import org.example.backend.sale.SaleService;
import org.example.backend.sale.VoidSaleService;
import org.example.backend.shop.CurrentShop;
import org.example.backend.shop.Shop;
import org.example.backend.shop.ShopRepository;
import org.example.backend.stock.OpeningStockService;
import org.example.backend.stock.ReceiveStockService;
import org.example.backend.stock.ReverseStockService;
import org.example.backend.stock.WriteOffService;
import org.example.backend.user.User;
import org.example.backend.user.UserRepository;
import org.example.backend.user.UserRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** K1: expiry dates and the "how much is probably left" estimate, on fresh shops. */
@SpringBootTest
@Transactional
class ExpiryIntegrationTest {

    @Autowired private CurrentShop currentShop;
    @Autowired private ShopRepository shopRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductManagementService productManagementService;
    @Autowired private ReceiveStockService receiveStockService;
    @Autowired private ReverseStockService reverseStockService;
    @Autowired private WriteOffService writeOffService;
    @Autowired private SaleService saleService;
    @Autowired private VoidSaleService voidSaleService;
    @Autowired private ExpiryService expiryService;
    @Autowired private OpeningStockService openingStockService;
    @Autowired private DashboardService dashboardService;

    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);
    private User owner;
    private User staff;
    private Product product;

    @BeforeEach
    void setUp() {
        Shop shop = shopRepository.saveAndFlush(new Shop("Expiry Shop A"));
        owner = userRepository.save(new User(shop, "Expiry Owner A", UserRole.OWNER));
        staff = new User(shop, "Expiry Staff A", UserRole.STAFF);
        staff.setPinHash("x");
        staff = userRepository.save(staff);
        product = productRepository.save(new Product(shop, "Expiry Chicken", ProductUnit.KG,
                new BigDecimal("10.00"), new BigDecimal("2.00")));
        currentShop.set(shop);
    }

    @AfterEach
    void clear() {
        currentShop.clear();
    }

    private Long receive(String quantity, LocalDate expiry) {
        return receiveStockService.receive(product.getId(), null, new BigDecimal(quantity), null, expiry, owner)
                .movement().getId();
    }

    private Long sell(String quantity) {
        return saleService.confirmSale(List.of(new SaleService.LineRequest(
                product.getId(), new BigDecimal(quantity), BigDecimal.ZERO)), staff.getId()).receiptNumber();
    }

    private void assertLeft(String... expectedSoonestFirst) {
        assertThat(expiryService.list()).extracting(b -> b.remaining().stripTrailingZeros().toPlainString())
                .containsExactly(expectedSoonestFirst);
    }

    @Test
    void theStockExpiringSoonestIsAssumedToSellFirst() {
        receive("20", today.plusDays(10));
        receive("30", today.plusDays(60));
        sell("15");
        assertLeft("5", "30");
        sell("10");
        assertLeft("0", "25");
    }

    @Test
    void aSoldOutBatchDoesNotComeBackWhenMoreStockArrives() {
        receive("20", today.plusDays(10));
        sell("20");
        receive("50", null);
        assertLeft("0");
    }

    @Test
    void anUndatedLaterDeliveryIsNotCountedAsTheOldBatch() {
        receive("20", today.plusDays(10));
        sell("15");
        receive("50", null);
        assertLeft("5");
        sell("52"); // 3 left on the shelf, all from the newer delivery
        assertLeft("0");
    }

    @Test
    void aVoidedSaleGivesTheBatchBack() {
        receive("20", today.plusDays(10));
        Long receipt = sell("20");
        voidSaleService.voidSale(receipt, null, owner);
        assertLeft("20");
    }

    @Test
    void writingOffExpiredStockClearsIt() {
        receive("5", today.minusDays(1));
        receive("10", today.plusDays(90));
        writeOffService.writeOff(product.getId(), new BigDecimal("5"), "expired", owner);
        assertLeft("0", "10");
        assertThat(expiryService.needingAttention()).isEmpty();
    }

    @Test
    void aReversedDeliveryTakesItsDateWithIt() {
        Long delivery = receive("20", today.plusDays(10));
        reverseStockService.reverseEntry(delivery, null, owner);
        assertThat(expiryService.list()).isEmpty();
    }

    @Test
    void stockAlreadyOnTheShelfCanBeDatedEditedAndRemoved() {
        receive("30", null);
        expiryService.add(product.getId(), new BigDecimal("8"), today.plusDays(5), owner);
        assertLeft("8");

        Long id = expiryService.list().get(0).id();
        expiryService.change(id, new BigDecimal("6"), today.plusDays(7));
        assertThat(expiryService.list().get(0).expiryDate()).isEqualTo(today.plusDays(7));
        assertLeft("6");

        expiryService.remove(id, owner);
        assertThat(expiryService.list()).isEmpty();
        assertThatThrownBy(() -> expiryService.remove(id, owner)).hasMessageContaining("No expiry entry");
    }

    @Test
    void openingStockCanBeDatedAndReversingItDropsTheDate() {
        openingStockService.recordOpeningBalances(Map.of(product.getId(), new BigDecimal("12")),
                Map.of(product.getId(), today.plusDays(10)), owner);
        assertLeft("12");
        sell("2");
        assertLeft("10");

        Long opening = reverseStockService.reversibleMovements(product.getId()).get(0).getId();
        reverseStockService.reverseEntry(opening, null, owner);
        assertThat(expiryService.list()).isEmpty();
    }

    @Test
    void anOpeningDateWithNoStockIsRejected() {
        assertThatThrownBy(() -> openingStockService.recordOpeningBalances(
                Map.of(product.getId(), BigDecimal.ZERO), Map.of(product.getId(), today), owner))
                .hasMessageContaining("no stock");
    }

    @Test
    void leavingTheAmountBlankDatesEverythingInStock() {
        assertThatThrownBy(() -> expiryService.add(product.getId(), null, today.plusDays(5), owner))
                .hasMessageContaining("no stock");

        receive("30", null);
        expiryService.add(product.getId(), null, today.plusDays(5), owner);
        assertThat(expiryService.list().get(0).quantity()).isEqualByComparingTo("30");
    }

    @Test
    void statusFollowsTheProductsWarningDays() {
        receive("1", today.minusDays(1));
        receive("1", today);
        receive("1", today.plusDays(30));
        receive("1", today.plusDays(31));
        assertThat(expiryService.list()).extracting(b -> b.status().name())
                .containsExactly("EXPIRED", "SOON", "SOON", "LATER");
        assertThat(dashboardService.summary().expiring()).hasSize(3);

        productManagementService.updateProduct(product.getId(), product.getName(), ProductUnit.KG,
                new BigDecimal("10.00"), new BigDecimal("2.00"), null, null, owner,
                new ProductManagementService.ExpirySettings(5, 3));
        assertThat(expiryService.list()).extracting(b -> b.status().name())
                .containsExactly("EXPIRED", "SOON", "LATER", "LATER");
        assertThat(receiveStockService.listStatus().get(0).product().getShelfLifeDays()).isEqualTo(5);
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> expiryService.add(product.getId(), BigDecimal.ZERO, today, owner))
                .hasMessageContaining("greater than zero");
        assertThatThrownBy(() -> expiryService.add(product.getId(), BigDecimal.ONE, null, owner))
                .hasMessageContaining("required");
        assertThatThrownBy(() -> expiryService.add(product.getId(), BigDecimal.ONE, today.plusYears(200), owner))
                .hasMessageContaining("year");
    }

    @Test
    void anotherShopsBatchesAndIdsAreInvisible() {
        receive("20", today.plusDays(10));
        Long mine = expiryService.list().get(0).id();

        Shop other = shopRepository.saveAndFlush(new Shop("Expiry Shop B"));
        User otherOwner = userRepository.save(new User(other, "Expiry Owner B", UserRole.OWNER));
        currentShop.set(other);

        assertThat(expiryService.list()).isEmpty();
        assertThat(dashboardService.summary().expiring()).isEmpty();
        assertThatThrownBy(() -> expiryService.add(product.getId(), BigDecimal.ONE, today, otherOwner))
                .hasMessageContaining("No product");
        assertThatThrownBy(() -> expiryService.change(mine, BigDecimal.ONE, today))
                .hasMessageContaining("No expiry entry");
        assertThatThrownBy(() -> expiryService.remove(mine, otherOwner))
                .hasMessageContaining("No expiry entry");
    }
}
