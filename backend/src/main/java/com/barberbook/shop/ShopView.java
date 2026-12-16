package com.barberbook.shop;

/**
 * What the API shows about a shop. The timezone is an IANA name such as "Asia/Kolkata".
 * city, area, address and tagline are optional details and may be null.
 */
public record ShopView(long id, String name, String timezone, String city, String area, String address,
                       String tagline) {

    public static ShopView of(Shop shop) {
        return new ShopView(shop.getId(), shop.getName(), shop.getTimezone().getId(), shop.getCity(), shop.getArea(),
                shop.getAddress(), shop.getTagline());
    }
}
