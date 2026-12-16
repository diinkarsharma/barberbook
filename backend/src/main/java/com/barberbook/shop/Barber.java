package com.barberbook.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

@Entity
@Table(name = "barbers")
public class Barber {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shop_id", nullable = false, updatable = false)
    private Long shopId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(nullable = false)
    private boolean active;

    /** What the barber is known for, e.g. "Skin fades". Optional (V4). */
    private String specialty;

    protected Barber() {
    }

    private Barber(long shopId, long userId, String displayName) {
        this.shopId = shopId;
        this.userId = userId;
        this.displayName = Objects.requireNonNull(displayName);
        this.active = true;
    }

    public static Barber create(long shopId, long userId, String displayName) {
        return new Barber(shopId, userId, displayName);
    }

    public Long getId() {
        return id;
    }

    public Long getShopId() {
        return shopId;
    }

    public Long getUserId() {
        return userId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isActive() {
        return active;
    }

    public String getSpecialty() {
        return specialty;
    }

    public void setSpecialty(String specialty) {
        this.specialty = specialty;
    }
}
