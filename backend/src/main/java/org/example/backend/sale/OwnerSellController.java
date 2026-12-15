package org.example.backend.sale;

import org.example.backend.user.User;
import org.example.backend.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The owner selling at the counter from her own login. mvp.md has always said
 * the owner can record a sale; this is the route for it. It lives under
 * /api/owner/** (Clerk JWT, no PIN session, no paired device) and calls the
 * same SaleService.confirmSale as the staff screen, so every sale rule
 * (discount cap, decimals, stock movement, receipt numbering) is shared.
 * The sale is tagged with the owner's own user row. The shop comes from the
 * owner's login via OwnerShopFilter, never from the request.
 */
@RestController
@RequestMapping("/api/owner/sell")
public class OwnerSellController {

    private final SaleService saleService;
    private final SaleableCatalog saleableCatalog;
    private final UserRepository userRepository;

    public OwnerSellController(SaleService saleService, SaleableCatalog saleableCatalog,
                                UserRepository userRepository) {
        this.saleService = saleService;
        this.saleableCatalog = saleableCatalog;
        this.userRepository = userRepository;
    }

    @GetMapping
    public List<SaleController.SaleableProductResponse> products() {
        return saleableCatalog.list();
    }

    @PostMapping
    public SaleController.SaleResponse confirm(@RequestBody SaleController.ConfirmSaleRequest request,
                                                @AuthenticationPrincipal Jwt jwt) {
        // SecurityConfig already guarantees this JWT resolved to an OWNER user.
        User owner = userRepository.findByClerkUserId(jwt.getSubject()).orElseThrow();
        // Parsed first so a bad method is a 400 before anything else runs.
        PaymentMethod paymentMethod = PaymentMethod.parse(request.paymentMethod());
        List<SaleService.LineRequest> lines = request.lines() == null ? List.of() : request.lines().stream()
                .map(line -> new SaleService.LineRequest(line.productId(), line.quantity(), line.discount()))
                .toList();
        return SaleController.SaleResponse.from(saleService.confirmSale(lines, owner.getId(), paymentMethod));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public SaleController.ErrorResponse handleBadInput(IllegalArgumentException ex) {
        return new SaleController.ErrorResponse(ex.getMessage());
    }
}
