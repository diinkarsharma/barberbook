package com.barberbook.schedule;

import com.barberbook.common.error.NotFoundException;
import com.barberbook.security.CurrentUser;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.ShopRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Gate 2, ownership: may this caller manage this barber's schedule?
 * <ul>
 *   <li>BARBER: only their own barber record (barbers.user_id = caller id)</li>
 *   <li>OWNER: any barber in a shop they own (shops.owner_id = caller id)</li>
 *   <li>CUSTOMER: never</li>
 * </ul>
 * Both sides of each comparison are trustworthy: the caller id comes from the verified token,
 * and the owner comes from the database, looked up from the barber, never from the request.
 */
@Component
public class BarberAccessPolicy {

    private final BarberRepository barbers;
    private final ShopRepository shops;

    public BarberAccessPolicy(BarberRepository barbers, ShopRepository shops) {
        this.barbers = barbers;
        this.shops = shops;
    }

    /** Returns the barber when allowed; throws 404 if it doesn't exist and 403 if the caller may not manage it. */
    public Barber requireCanManage(CurrentUser caller, long barberId) {
        Barber barber = barbers.findById(barberId).orElseThrow(() -> new NotFoundException("Barber", barberId));
        boolean allowed = switch (caller.role()) {
            case BARBER -> barber.getUserId() == caller.id();
            case OWNER -> shops.findById(barber.getShopId())
                    .map(shop -> shop.getOwnerId() == caller.id())
                    .orElse(false);
            case CUSTOMER -> false;
        };
        if (!allowed) {
            throw new AccessDeniedException("User " + caller.id() + " may not manage barber " + barberId);
        }
        return barber;
    }
}
