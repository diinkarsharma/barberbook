package com.barberbook.shop;

/** priceDisplay is text for showing only, for example "Rs 300"; there are no payments. */
public record ServiceView(long id, long shopId, String name, int durationMinutes, String priceDisplay) {

    public static ServiceView of(ServiceOffering service) {
        return new ServiceView(service.getId(), service.getShopId(), service.getName(),
                service.getDurationMinutes(), service.getPriceDisplay());
    }
}
