package com.barberbook.dev;

import com.barberbook.dev.DemoCatalog.BarberSpec;
import com.barberbook.dev.DemoCatalog.ServiceSpec;
import com.barberbook.dev.DemoCatalog.ShopSpec;
import com.barberbook.dev.DemoCatalog.Shift;
import com.barberbook.schedule.BarberBreak;
import com.barberbook.schedule.BarberBreakRepository;
import com.barberbook.schedule.BarberShift;
import com.barberbook.schedule.BarberShiftRepository;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.ServiceOffering;
import com.barberbook.shop.ServiceOfferingRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import com.barberbook.user.Role;
import com.barberbook.user.UserAccount;
import com.barberbook.user.UserAccountRepository;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Demo data for local development (the shops in {@link DemoCatalog}). Runs only with the "dev" profile.
 *
 * It ADDS what is missing and never deletes or overwrites: a shop is matched by name, an account by email,
 * a barber by its account, a service by name within its shop. So restarting creates no duplicates, and a
 * database seeded by an older version (2 shops) is upgraded in place, keeping its ids and bookings.
 * Existing shop details and barber specialties are only filled in when still empty.
 *
 * All demo accounts share one password taken from the DEMO_PASSWORD env var: no password is written in code.
 */
@Component
@Profile("dev")
public class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);
    private static final String EMAIL_DOMAIN = "@barberbook.local";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final UserAccountRepository users;
    private final ShopRepository shops;
    private final BarberRepository barbers;
    private final ServiceOfferingRepository services;
    private final BarberShiftRepository shifts;
    private final BarberBreakRepository breaks;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String demoPassword;

    /** BCrypt hash of DEMO_PASSWORD, made on first need (hashing is slow on purpose, and often not needed). */
    private String passwordHash;
    private Counts created = new Counts();

    public DevDataSeeder(UserAccountRepository users, ShopRepository shops, BarberRepository barbers,
                         ServiceOfferingRepository services, BarberShiftRepository shifts,
                         BarberBreakRepository breaks, PasswordEncoder passwordEncoder, Clock clock,
                         @Value("${barberbook.seed.password:}") String demoPassword) {
        this.users = users;
        this.shops = shops;
        this.barbers = barbers;
        this.services = services;
        this.shifts = shifts;
        this.breaks = breaks;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.demoPassword = demoPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        created = new Counts();
        for (ShopSpec spec : DemoCatalog.SHOPS) {
            seedShop(spec);
        }
        for (List<String> customer : DemoCatalog.CUSTOMERS) {
            userId(customer.get(0), customer.get(1), Role.CUSTOMER);
        }
        if (created.isEmpty()) {
            log.info("Demo data already complete ({} shops), nothing to add", DemoCatalog.SHOPS.size());
        } else {
            log.info("Demo data added: {} shops, {} barbers, {} services, {} accounts (*{}, password from DEMO_PASSWORD)",
                    created.shops, created.barbers, created.services, created.accounts, EMAIL_DOMAIN);
        }
    }

    private void seedShop(ShopSpec spec) {
        Shop shop = shops.findFirstByNameOrderByIdAsc(spec.name()).orElseGet(() -> {
            created.shops++;
            return shops.save(Shop.create(userId(spec.ownerHandle(), spec.ownerName(), Role.OWNER), spec.name(), INDIA));
        });
        if (shop.getCity() == null) {
            shop.describe(spec.city(), spec.area(), spec.address(), spec.tagline());
        }
        long shopId = shop.getId();

        Set<String> haveServices = services.findByShopIdOrderByNameAsc(shopId).stream()
                .map(ServiceOffering::getName).collect(Collectors.toSet());
        for (ServiceSpec service : spec.tier().services) {
            if (!haveServices.contains(service.name())) {
                services.save(ServiceOffering.create(shopId, service.name(), service.minutes(), service.priceDisplay()));
                created.services++;
            }
        }

        for (BarberSpec barberSpec : spec.barbers()) {
            long userId = userId(barberSpec.handle(), barberSpec.name(), Role.BARBER);
            Barber barber = barbers.findByUserId(userId).orElseGet(() -> {
                Barber fresh = barbers.save(Barber.create(shopId, userId, barberSpec.name()));
                weekly(fresh.getId(), barberSpec.shift());
                created.barbers++;
                return fresh;
            });
            if (barber.getSpecialty() == null) {
                barber.setSpecialty(barberSpec.specialty());
            }
        }
    }

    /** The id of the account with this handle, creating it if it doesn't exist yet. */
    private long userId(String handle, String name, Role role) {
        String email = handle + EMAIL_DOMAIN;
        return users.findByEmail(email).map(UserAccount::getId).orElseGet(() -> {
            created.accounts++;
            return users.save(UserAccount.create(email, passwordHash(), name, role, clock.instant())).getId();
        });
    }

    private String passwordHash() {
        if (passwordHash == null) {
            if (demoPassword == null || demoPassword.length() < 8) {
                throw new IllegalStateException(
                        "The dev profile needs DEMO_PASSWORD (8+ characters) in .env to create demo accounts");
            }
            passwordHash = passwordEncoder.encode(demoPassword);
        }
        return passwordHash;
    }

    /** Same shift and one break on each listed day. */
    private void weekly(long barberId, Shift shift) {
        for (DayOfWeek day : shift.days()) {
            shifts.save(BarberShift.create(barberId, day, shift.start(), shift.end()));
            breaks.save(BarberBreak.create(barberId, day, shift.breakStart(), shift.breakEnd()));
        }
    }

    private static final class Counts {
        int shops;
        int barbers;
        int services;
        int accounts;

        boolean isEmpty() {
            return shops + barbers + services + accounts == 0;
        }
    }
}
