package org.example.backend.shop;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "shops")
public class Shop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false)
    private boolean active = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ShopStatus status = ShopStatus.ACTIVE;

    @Column(name = "status_changed_at")
    private Instant statusChangedAt;

    // Typed by Carl; shown in the admin list and never acted on by code.
    @Column(name = "paid_through")
    private LocalDate paidThrough;

    // Only ever changed by ShopRepository.nextReceiptNumber (an atomic
    // UPDATE ... RETURNING), never through this entity, so it can't be
    // clobbered by a stale flush.
    @Column(name = "next_receipt_number", nullable = false, insertable = false, updatable = false)
    private Long nextReceiptNumber;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Shop() {
    }

    public Shop(String name) {
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public ShopStatus getStatus() {
        return status;
    }

    public void setStatus(ShopStatus status) {
        this.status = status;
        this.statusChangedAt = Instant.now();
    }

    public Instant getStatusChangedAt() {
        return statusChangedAt;
    }

    public LocalDate getPaidThrough() {
        return paidThrough;
    }

    public void setPaidThrough(LocalDate paidThrough) {
        this.paidThrough = paidThrough;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
