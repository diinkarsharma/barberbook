package com.barberbook.shop;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A service a shop offers, such as "Haircut, 30 minutes".
 * Named ServiceOffering (not Service) so it never clashes with Spring's @Service annotation.
 */
@Entity
@Table(name = "services")
public class ServiceOffering {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shop_id", nullable = false, updatable = false)
    private Long shopId;

    @Column(nullable = false)
    private String name;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(name = "price_display", nullable = false)
    private String priceDisplay;

    protected ServiceOffering() {
    }

    private ServiceOffering(long shopId, String name, int durationMinutes, String priceDisplay) {
        if (durationMinutes <= 0 || durationMinutes > 480) {
            throw new IllegalArgumentException("durationMinutes must be between 1 and 480");
        }
        this.shopId = shopId;
        this.name = Objects.requireNonNull(name);
        this.durationMinutes = durationMinutes;
        this.priceDisplay = Objects.requireNonNull(priceDisplay);
    }

    public static ServiceOffering create(long shopId, String name, int durationMinutes, String priceDisplay) {
        return new ServiceOffering(shopId, name, durationMinutes, priceDisplay);
    }

    /**
     * The first number in the display text, e.g. 300 for "Rs 300", or null if there is none ("Ask in shop").
     * Only used to show "from Rs 250" on a shop card; there are no payments, so the text stays the source of truth.
     */
    public Integer priceRupees() {
        Matcher digits = PRICE_DIGITS.matcher(priceDisplay.replace(",", ""));
        return digits.find() ? Integer.valueOf(digits.group()) : null;
    }

    private static final Pattern PRICE_DIGITS = Pattern.compile("\\d+");

    public Duration duration() {
        return Duration.ofMinutes(durationMinutes);
    }

    public Long getId() {
        return id;
    }

    public Long getShopId() {
        return shopId;
    }

    public String getName() {
        return name;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public String getPriceDisplay() {
        return priceDisplay;
    }
}
