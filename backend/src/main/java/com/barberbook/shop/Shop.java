package com.barberbook.shop;

import com.barberbook.common.jpa.ZoneIdConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.ZoneId;
import java.util.Objects;

@Entity
@Table(name = "shops")
public class Shop {

    public static final ZoneId DEFAULT_TIMEZONE = ZoneId.of("Asia/Kolkata");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private Long ownerId;

    @Column(nullable = false)
    private String name;

    @Convert(converter = ZoneIdConverter.class)
    @Column(nullable = false)
    private ZoneId timezone;

    // Optional details for the shop pages (V4). A shop works without them.
    private String city;

    private String area;

    private String address;

    private String tagline;

    protected Shop() {
    }

    private Shop(long ownerId, String name, ZoneId timezone) {
        this.ownerId = ownerId;
        this.name = Objects.requireNonNull(name);
        this.timezone = Objects.requireNonNull(timezone);
    }

    public static Shop create(long ownerId, String name, ZoneId timezone) {
        return new Shop(ownerId, name, timezone);
    }

    public Long getId() {
        return id;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public String getName() {
        return name;
    }

    public ZoneId getTimezone() {
        return timezone;
    }

    /** Sets where the shop is and its one-line description. Any of them may be null. */
    public void describe(String city, String area, String address, String tagline) {
        this.city = city;
        this.area = area;
        this.address = address;
        this.tagline = tagline;
    }

    public String getCity() {
        return city;
    }

    public String getArea() {
        return area;
    }

    public String getAddress() {
        return address;
    }

    public String getTagline() {
        return tagline;
    }
}
