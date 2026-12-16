package org.example.backend.notify;

import org.example.backend.shop.Shop;
import org.example.backend.shop.ShopRepository;
import org.example.backend.shop.TestShops;
import org.example.backend.user.User;
import org.example.backend.user.UserRepository;
import org.example.backend.user.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * app.sms.enabled=true here so the real SmsNotifier bean (rather than
 * LoggingNotifier) is wired into this test's context. The gateway itself is
 * swapped for a hand-rolled recording fake via @TestConfiguration/@Primary —
 * same pattern StockCrossingIntegrationTest uses for Notifier — so no test
 * here ever calls out to real Arkesel.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = "app.sms.enabled=true")
class SmsNotifierIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private SmsNotifier smsNotifier;

    @Autowired
    private RecordingSmsGateway smsGateway;

    @BeforeEach
    void resetGateway() {
        smsGateway.sent.clear();
        smsGateway.failNext = false;
    }

    @Test
    void sendsToTheOwnersConfiguredPhoneNumber() {
        User owner = new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER);
        owner.setPhoneNumber("+233241234567");
        userRepository.save(owner);

        smsNotifier.send(TestShops.ONE, "Chicken is at 5.00 KG (alert level 10.00)");

        assertThat(smsGateway.sent).hasSize(1);
        assertThat(smsGateway.sent.get(0).to()).isEqualTo("+233241234567");
        assertThat(smsGateway.sent.get(0).body()).isEqualTo("Chicken is at 5.00 KG (alert level 10.00)");
    }

    @Test
    void ignoresADeactivatedOwnerEvenIfItSortsFirstAndHasAPhoneNumber() {
        User stale = new User(TestShops.ONE, "Aaa stale owner", UserRole.OWNER);
        stale.setPhoneNumber("+233200000000");
        stale.setActive(false);
        userRepository.save(stale);
        User owner = new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER);
        owner.setPhoneNumber("+233241234567");
        userRepository.save(owner);

        smsNotifier.send(TestShops.ONE, "Chicken is at 5.00 KG (alert level 10.00)");

        assertThat(smsGateway.sent).hasSize(1);
        assertThat(smsGateway.sent.get(0).to()).isEqualTo("+233241234567");
    }

    @Test
    void textsOnlyTheOwnerOfTheShopThatCrossed() {
        Shop two = shopRepository.saveAndFlush(new Shop("Notifier Shop Two"));
        User ownerOne = new User(TestShops.ONE, "Aaa Owner One", UserRole.OWNER);
        ownerOne.setPhoneNumber("+233200000001");
        userRepository.save(ownerOne);
        User ownerTwo = new User(two, "Zzz Owner Two", UserRole.OWNER);
        ownerTwo.setPhoneNumber("+233200000002");
        userRepository.save(ownerTwo);

        smsNotifier.send(two, "Chicken is at 5.00 KG (alert level 10.00)");

        assertThat(smsGateway.sent).hasSize(1);
        assertThat(smsGateway.sent.get(0).to()).isEqualTo("+233200000002");
    }

    @Test
    void aLockedShopGetsNoText() {
        Shop locked = shopRepository.saveAndFlush(new Shop("Locked Notifier Shop"));
        User owner = new User(locked, "Locked Owner", UserRole.OWNER);
        owner.setPhoneNumber("+233200000009");
        userRepository.save(owner);

        for (var status : new org.example.backend.shop.ShopStatus[] {
                org.example.backend.shop.ShopStatus.OWNER_LOCKED, org.example.backend.shop.ShopStatus.FULL_LOCKED}) {
            locked.setStatus(status);
            assertThat(smsNotifier.send(locked, "Chicken is low")).isFalse();
        }
        // A reminder still gets alerts: only the locks stop them.
        locked.setStatus(org.example.backend.shop.ShopStatus.REMINDER);
        assertThat(smsNotifier.send(locked, "Chicken is low")).isTrue();
        assertThat(smsGateway.sent).hasSize(1);
    }

    @Test
    void doesNothingWhenOwnerHasNoPhoneNumberSetYet() {
        userRepository.save(new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER));

        assertThat(smsNotifier.send(TestShops.ONE, "Chicken is at 5.00 KG (alert level 10.00)")).isFalse();

        assertThat(smsGateway.sent).isEmpty();
    }

    @Test
    void swallowsAGatewayFailureRatherThanPropagatingIt() {
        User owner = new User(TestShops.ONE, "Aunt Amerley", UserRole.OWNER);
        owner.setPhoneNumber("+233241234567");
        userRepository.save(owner);
        smsGateway.failNext = true;

        assertThatCode(() -> assertThat(smsNotifier.send(TestShops.ONE, "Chicken is at 5.00 KG (alert level 10.00)"))
                .isFalse()).doesNotThrowAnyException();
        // The next one goes, and says so.
        assertThat(smsNotifier.send(TestShops.ONE, "Chicken is at 5.00 KG (alert level 10.00)")).isTrue();
    }

    @TestConfiguration
    static class RecordingSmsGatewayConfig {

        @Bean
        @Primary
        RecordingSmsGateway recordingSmsGateway() {
            return new RecordingSmsGateway();
        }
    }

    static class RecordingSmsGateway implements SmsGateway {

        record Sent(String to, String body) {
        }

        final List<Sent> sent = new ArrayList<>();
        boolean failNext = false;

        @Override
        public void send(String toE164, String body) {
            if (failNext) {
                failNext = false;
                throw new RuntimeException("simulated gateway failure");
            }
            sent.add(new Sent(toE164, body));
        }
    }
}
