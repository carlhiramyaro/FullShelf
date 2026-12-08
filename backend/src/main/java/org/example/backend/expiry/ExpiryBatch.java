package org.example.backend.expiry;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.example.backend.product.Product;
import org.example.backend.shop.Shop;
import org.example.backend.stock.StockMovement;
import org.example.backend.user.User;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * "This much of this product expires on this date." A note beside the ledger, not
 * part of it, so it can be corrected. The shop is copied from the product.
 */
@Entity
@Table(name = "expiry_batches")
public class ExpiryBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id", nullable = false, updatable = false)
    private Shop shop;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal quantity;

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    // The delivery or opening entry it came in; null when added by hand.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "movement_id", updatable = false)
    private StockMovement movement;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "removed_at")
    private Instant removedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "removed_by")
    private User removedBy;

    @Column(name = "alerted_at")
    private Instant alertedAt;

    protected ExpiryBatch() {
    }

    public ExpiryBatch(Product product, BigDecimal quantity, LocalDate expiryDate, StockMovement movement,
                       User createdBy) {
        this.product = product;
        this.shop = product.getShop();
        this.quantity = quantity;
        this.expiryDate = expiryDate;
        this.movement = movement;
        this.createdBy = createdBy;
    }

    public void change(BigDecimal quantity, LocalDate expiryDate) {
        // A new date is a new thing to warn about.
        if (!expiryDate.equals(this.expiryDate)) {
            this.alertedAt = null;
        }
        this.quantity = quantity;
        this.expiryDate = expiryDate;
    }

    public void remove(User owner) {
        this.removedAt = Instant.now();
        this.removedBy = owner;
    }

    public void markAlerted() {
        this.alertedAt = Instant.now();
    }

    public Instant getAlertedAt() { return alertedAt; }
    public Long getId() { return id; }
    public Product getProduct() { return product; }
    public BigDecimal getQuantity() { return quantity; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public StockMovement getMovement() { return movement; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getRemovedAt() { return removedAt; }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
