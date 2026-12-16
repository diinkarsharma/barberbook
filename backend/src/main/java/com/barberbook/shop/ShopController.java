package com.barberbook.shop;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Browsing. Any logged-in user (customer, barber or owner) may read these. */
@RestController
@RequestMapping("/api/v1/shops")
class ShopController {

    private final ShopQueryService shopQueryService;

    ShopController(ShopQueryService shopQueryService) {
        this.shopQueryService = shopQueryService;
    }

    @GetMapping
    List<ShopSummary> listShops() {
        return shopQueryService.listShops();
    }

    @GetMapping("/{shopId}")
    ShopSummary getShop(@PathVariable long shopId) {
        return shopQueryService.getShop(shopId);
    }

    @GetMapping("/{shopId}/barbers")
    List<BarberView> listBarbers(@PathVariable long shopId) {
        return shopQueryService.listBarbers(shopId);
    }

    @GetMapping("/{shopId}/services")
    List<ServiceView> listServices(@PathVariable long shopId) {
        return shopQueryService.listServices(shopId);
    }
}
