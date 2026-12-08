package org.example.backend.product;

import org.example.backend.shop.Shop;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.FetchType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "products")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ProductUnit unit;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(name = "alert_level", nullable = false, precision = 10, scale = 2)
    private BigDecimal alertLevel;

    @Column(name = "carton_weight", precision = 10, scale = 2)
    private BigDecimal cartonWeight;

    // Latest cost per kg/unit; null until the owner sets one. Only ProductCostService
    // writes it, so the one-time fill of old sale lines can't be skipped.
    @Column(name = "cost_price", precision = 12, scale = 2)
    private BigDecimal costPrice;

    // Both optional. Shelf life pre-fills the expiry date on Receive stock; warning days
    // is how early to flag a batch (null means ExpiryService's default).
    @Column(name = "shelf_life_days")
    private Integer shelfLifeDays;

    @Column(name = "expiry_warning_days")
    private Integer expiryWarningDays;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id", nullable = false, updatable = false)
    private Shop shop;

    protected Product() {
    }

    public Product(Shop shop, String name, ProductUnit unit, BigDecimal price, BigDecimal alertLevel) {
        this.shop = shop;
        this.name = name;
        this.unit = unit;
        this.price = price;
        this.alertLevel = alertLevel;
    }

    public Shop getShop() {
        return shop;
    }

    public BigDecimal getCostPrice() {
        return costPrice;
    }

    void setCostPrice(BigDecimal costPrice) {
        this.costPrice = costPrice;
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

    public ProductUnit getUnit() {
        return unit;
    }

    public void setUnit(ProductUnit unit) {
        this.unit = unit;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public BigDecimal getAlertLevel() {
        return alertLevel;
    }

    public void setAlertLevel(BigDecimal alertLevel) {
        this.alertLevel = alertLevel;
    }

    public BigDecimal getCartonWeight() {
        return cartonWeight;
    }

    public void setCartonWeight(BigDecimal cartonWeight) {
        this.cartonWeight = cartonWeight;
    }

    public Integer getShelfLifeDays() {
        return shelfLifeDays;
    }

    public void setShelfLifeDays(Integer shelfLifeDays) {
        this.shelfLifeDays = shelfLifeDays;
    }

    public Integer getExpiryWarningDays() {
        return expiryWarningDays;
    }

    public void setExpiryWarningDays(Integer expiryWarningDays) {
        this.expiryWarningDays = expiryWarningDays;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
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
