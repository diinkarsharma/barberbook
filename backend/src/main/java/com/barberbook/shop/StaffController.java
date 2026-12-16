package com.barberbook.shop;

import com.barberbook.common.error.NotFoundException;
import com.barberbook.security.CurrentUser;
import com.barberbook.user.Role;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lets the dashboard find the caller's own barber record or shops. The caller comes only from the token. */
@RestController
class StaffController {

    private final BarberRepository barbers;
    private final ShopRepository shops;

    StaffController(BarberRepository barbers, ShopRepository shops) {
        this.barbers = barbers;
        this.shops = shops;
    }

    @GetMapping("/api/v1/staff/me")
    @PreAuthorize("hasAnyRole('BARBER', 'OWNER')")
    @Transactional(readOnly = true)
    StaffView me(@AuthenticationPrincipal Jwt jwt) {
        CurrentUser caller = CurrentUser.from(jwt);
        if (caller.role() == Role.OWNER) {
            return new StaffView(null, shops.findByOwnerIdOrderByNameAsc(caller.id()).stream().map(ShopView::of).toList());
        }
        Barber barber = barbers.findByUserId(caller.id())
                .orElseThrow(() -> new NotFoundException("Barber for user", caller.id()));
        Shop shop = shops.findById(barber.getShopId()).orElseThrow(() -> new NotFoundException("Shop", barber.getShopId()));
        return new StaffView(BarberView.of(barber), List.of(ShopView.of(shop)));
    }
}
