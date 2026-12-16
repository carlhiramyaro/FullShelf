package org.example.backend.shop;

import org.example.backend.device.Device;
import org.example.backend.device.DeviceRepository;
import org.example.backend.security.OwnerJwtAuthoritiesConverter;
import org.example.backend.security.TokenHasher;
import org.example.backend.staff.StaffSession;
import org.example.backend.staff.StaffSessionRepository;
import org.example.backend.user.User;
import org.example.backend.user.UserRepository;
import org.example.backend.user.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * H1: what each shop status blocks. The status is read on every request, so a
 * change by the admin takes effect on the next call with no restart or cache.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ShopLockIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ShopRepository shopRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private DeviceRepository deviceRepository;
    @Autowired private StaffSessionRepository staffSessionRepository;
    @Autowired private TokenHasher tokenHasher;
    @Autowired private OwnerJwtAuthoritiesConverter ownerJwtAuthoritiesConverter;

    private Shop shop;
    private RequestPostProcessor ownerLogin;
    private String deviceToken;
    private String sessionToken;

    @BeforeEach
    void setUp() {
        shop = shopRepository.saveAndFlush(new Shop("Lock Test Shop"));
        String clerkId = "clerk_lock_" + System.nanoTime();
        User owner = new User(shop, "Lock Owner", UserRole.OWNER);
        owner.setClerkUserId(clerkId);
        userRepository.save(owner);
        ownerLogin = jwt().jwt(j -> j.subject(clerkId)).authorities(ownerJwtAuthoritiesConverter);

        User staff = userRepository.save(new User(shop, "Lock Staff", UserRole.STAFF));
        deviceToken = "lock-device-" + System.nanoTime();
        Device device = deviceRepository.save(new Device(shop, tokenHasher.hash(deviceToken)));
        sessionToken = "lock-session-" + System.nanoTime();
        staffSessionRepository.save(new StaffSession(staff, device, tokenHasher.hash(sessionToken)));
    }

    private void setStatus(ShopStatus status) {
        shop.setStatus(status);
        shopRepository.saveAndFlush(shop);
    }

    private void ownerRoutesWork() throws Exception {
        mockMvc.perform(get("/api/owner/sell").with(ownerLogin)).andExpect(status().isOk());
    }

    private void ownerRoutesBlockedButMeWorks(String expectedStatus) throws Exception {
        mockMvc.perform(get("/api/owner/sell").with(ownerLogin))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SHOP_LOCKED"));
        mockMvc.perform(get("/api/owner/stock/levels").with(ownerLogin))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SHOP_LOCKED"));
        mockMvc.perform(get("/api/owner/me").with(ownerLogin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shopStatus").value(expectedStatus));
    }

    private void tillWorks() throws Exception {
        mockMvc.perform(get("/api/staff/roster").header("X-Device-Token", deviceToken)).andExpect(status().isOk());
        mockMvc.perform(get("/api/staff/sales").header("X-Staff-Session-Token", sessionToken))
                .andExpect(status().isOk());
    }

    private void tillBlocked() throws Exception {
        mockMvc.perform(get("/api/staff/roster").header("X-Device-Token", deviceToken))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SHOP_LOCKED"));
        mockMvc.perform(get("/api/staff/sales").header("X-Staff-Session-Token", sessionToken))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SHOP_LOCKED"));
    }

    @Test
    void activeAndReminderBlockNothing() throws Exception {
        ownerRoutesWork();
        tillWorks();
        setStatus(ShopStatus.REMINDER);
        ownerRoutesWork();
        tillWorks();
        mockMvc.perform(get("/api/owner/me").with(ownerLogin)).andExpect(jsonPath("$.shopStatus").value("REMINDER"));
    }

    @Test
    void ownerLockedBlocksTheOwnerButTheTillKeepsSelling() throws Exception {
        setStatus(ShopStatus.OWNER_LOCKED);
        ownerRoutesBlockedButMeWorks("OWNER_LOCKED");
        tillWorks();
    }

    @Test
    void fullLockedBlocksTheTillToo() throws Exception {
        setStatus(ShopStatus.FULL_LOCKED);
        ownerRoutesBlockedButMeWorks("FULL_LOCKED");
        tillBlocked();
    }

    @Test
    void unlockingRestoresAccessOnTheNextRequest() throws Exception {
        setStatus(ShopStatus.FULL_LOCKED);
        tillBlocked();
        setStatus(ShopStatus.ACTIVE);
        ownerRoutesWork();
        tillWorks();
    }

    @Test
    void aLockOnOneShopDoesNotTouchAnother() throws Exception {
        Shop other = shopRepository.saveAndFlush(new Shop("Lock Other Shop"));
        String clerkId = "clerk_lock_other_" + System.nanoTime();
        User otherOwner = new User(other, "Other Owner", UserRole.OWNER);
        otherOwner.setClerkUserId(clerkId);
        userRepository.save(otherOwner);

        setStatus(ShopStatus.FULL_LOCKED);

        mockMvc.perform(get("/api/owner/sell")
                        .with(jwt().jwt(j -> j.subject(clerkId)).authorities(ownerJwtAuthoritiesConverter)))
                .andExpect(status().isOk());
    }
}
