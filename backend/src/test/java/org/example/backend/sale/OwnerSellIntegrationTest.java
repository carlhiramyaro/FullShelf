package org.example.backend.sale;

import org.example.backend.product.Product;
import org.example.backend.product.ProductRepository;
import org.example.backend.product.ProductUnit;
import org.example.backend.security.OwnerJwtAuthoritiesConverter;
import org.example.backend.shop.TestShops;
import org.example.backend.stock.StockBalanceService;
import org.example.backend.user.User;
import org.example.backend.user.UserRepository;
import org.example.backend.user.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The owner selling through /api/owner/sell (Clerk login, no PIN session).
 * The sale rules themselves are SaleIntegrationTest's job; this checks that
 * the owner route reaches them, tags the sale with the owner, and stays
 * behind the owner login. Cross-shop behaviour is in CrossShopIsolationHttpTest.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OwnerSellIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private StockBalanceService stockBalanceService;
    @Autowired
    private OwnerJwtAuthoritiesConverter ownerJwtAuthoritiesConverter;

    private RequestPostProcessor ownerLogin;
    private Product oil;

    @BeforeEach
    void setUp() {
        String clerkId = "clerk_owner_sell_" + System.nanoTime();
        User owner = new User(TestShops.ONE, "Owner Sell Test Owner", UserRole.OWNER);
        owner.setClerkUserId(clerkId);
        userRepository.save(owner);
        ownerLogin = jwt().jwt(j -> j.subject(clerkId)).authorities(ownerJwtAuthoritiesConverter);

        oil = productRepository.save(new Product(TestShops.ONE, "Owner Sell Test Oil " + System.nanoTime(),
                ProductUnit.UNIT, new BigDecimal("25.00"), new BigDecimal("5.00")));
    }

    private String body(String quantity, String discount, String method) {
        return "{\"lines\":[{\"productId\":" + oil.getId() + ",\"quantity\":" + quantity + ",\"discount\":"
                + discount + "}],\"paymentMethod\":" + (method == null ? "null" : "\"" + method + "\"") + "}";
    }

    @Test
    void anonymousRequestsAreRejected() throws Exception {
        mockMvc.perform(get("/api/owner/sell")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/owner/sell").contentType(MediaType.APPLICATION_JSON).content(body("1", "0", "CASH")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aStaffSessionTokenDoesNotOpenTheOwnerRoute() throws Exception {
        mockMvc.perform(get("/api/owner/sell").header("X-Staff-Session-Token", "anything"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aSignedInUserWhoIsNotAnOwnerIsForbidden() throws Exception {
        mockMvc.perform(get("/api/owner/sell")
                        .with(jwt().jwt(j -> j.subject("clerk_nobody_" + System.nanoTime()))
                                .authorities(ownerJwtAuthoritiesConverter)))
                .andExpect(status().isForbidden());
    }

    @Test
    void tilesListTheProductsWithTheirStock() throws Exception {
        mockMvc.perform(get("/api/owner/sell").with(ownerLogin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.productId==" + oil.getId() + ")].price").value(25.0))
                .andExpect(jsonPath("$[?(@.productId==" + oil.getId() + ")].stock").value(0));
    }

    @Test
    void ownerSaleIsTaggedWithTheOwnerAndTakesStockDown() throws Exception {
        mockMvc.perform(post("/api/owner/sell").with(ownerLogin).contentType(MediaType.APPLICATION_JSON)
                        .content(body("2", "5.00", "MOMO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staffName").value("Owner Sell Test Owner"))
                .andExpect(jsonPath("$.paymentMethod").value("MOMO"))
                .andExpect(jsonPath("$.total").value(45.0))
                .andExpect(jsonPath("$.lines[0].discount").value(5.0));

        assertThat(stockBalanceService.currentBalance(oil.getId())).isEqualByComparingTo("-2");
    }

    @Test
    void aMissingMethodIsCashAndAnUnknownOneIsRejected() throws Exception {
        mockMvc.perform(post("/api/owner/sell").with(ownerLogin).contentType(MediaType.APPLICATION_JSON)
                        .content(body("1", "0", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentMethod").value("CASH"));
        mockMvc.perform(post("/api/owner/sell").with(ownerLogin).contentType(MediaType.APPLICATION_JSON)
                        .content(body("1", "0", "CARD")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theSameSaleRulesApply() throws Exception {
        // Discount above the line total, an empty sale and a fractional unit quantity all fail with 400.
        mockMvc.perform(post("/api/owner/sell").with(ownerLogin).contentType(MediaType.APPLICATION_JSON)
                        .content(body("1", "30.00", "CASH")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/owner/sell").with(ownerLogin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\":[],\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/owner/sell").with(ownerLogin).contentType(MediaType.APPLICATION_JSON)
                        .content(body("1.5", "0", "CASH")))
                .andExpect(status().isBadRequest());
        assertThat(stockBalanceService.currentBalance(oil.getId())).isEqualByComparingTo("0");
    }

    @Test
    void anOwnerSaleCanBeVoidedAndAppearsInTheOwnersSalesList() throws Exception {
        String response = mockMvc.perform(post("/api/owner/sell").with(ownerLogin)
                        .contentType(MediaType.APPLICATION_JSON).content(body("1", "0", "CASH")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String receipt = response.replaceAll(".*\"receiptNumber\":(\\d+).*", "$1");

        mockMvc.perform(get("/api/owner/sales/" + receipt).with(ownerLogin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staffName").value("Owner Sell Test Owner"));
        mockMvc.perform(post("/api/owner/sales/" + receipt + "/void").with(ownerLogin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.voided").value(true));
        assertThat(stockBalanceService.currentBalance(oil.getId())).isEqualByComparingTo("0");
    }
}
