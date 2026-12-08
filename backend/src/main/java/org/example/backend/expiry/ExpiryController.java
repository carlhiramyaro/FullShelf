package org.example.backend.expiry;

import org.example.backend.user.User;
import org.example.backend.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Owner-only, under /api/owner/** so the Clerk-JWT chain already gates it. */
@RestController
@RequestMapping("/api/owner/expiry")
public class ExpiryController {

    private final ExpiryService expiryService;
    private final UserRepository userRepository;

    public ExpiryController(ExpiryService expiryService, UserRepository userRepository) {
        this.expiryService = expiryService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public List<ExpiryService.BatchView> list() {
        return expiryService.list();
    }

    @PostMapping
    public void add(@RequestBody AddRequest request, @AuthenticationPrincipal Jwt jwt) {
        expiryService.add(request.productId(), request.quantity(), request.expiryDate(), owner(jwt));
    }

    @PostMapping("/{id}")
    public void change(@PathVariable Long id, @RequestBody ChangeRequest request) {
        expiryService.change(id, request.quantity(), request.expiryDate());
    }

    @PostMapping("/{id}/remove")
    public void remove(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        expiryService.remove(id, owner(jwt));
    }

    // SecurityConfig already guarantees this JWT resolved to an OWNER user.
    private User owner(Jwt jwt) {
        return userRepository.findByClerkUserId(jwt.getSubject()).orElseThrow();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleBadInput(IllegalArgumentException ex) {
        return new ErrorResponse(ex.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse handleUnreadable() {
        return new ErrorResponse("Check the quantity and date");
    }

    public record AddRequest(Long productId, BigDecimal quantity, LocalDate expiryDate) {
    }

    public record ChangeRequest(BigDecimal quantity, LocalDate expiryDate) {
    }

    public record ErrorResponse(String message) {
    }
}
