package com.barberbook.dev;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.schedule.BarberBreakRepository;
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
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The seeder bean only exists with the "dev" profile, which tests don't use,
 * so the test builds one by hand with the real repositories.
 * Expected counts are derived from {@link DemoCatalog}, so adding a demo shop doesn't break the test.
 */
@IntegrationTest
class DevDataSeederTest {

    private static final String DEMO_PASSWORD = "test-demo-password";

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired UserAccountRepository users;
    @Autowired ShopRepository shops;
    @Autowired BarberRepository barbers;
    @Autowired ServiceOfferingRepository services;
    @Autowired BarberShiftRepository shifts;
    @Autowired BarberBreakRepository breaks;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired Clock clock;

    @BeforeEach
    @AfterEach
    void cleanDatabase() {
        DatabaseCleaner.truncateAll(jdbc);
    }

    private DevDataSeeder seeder(String password) {
        return new DevDataSeeder(users, shops, barbers, services, shifts, breaks, passwordEncoder, clock, password);
    }

    private static long expectedShops() {
        return DemoCatalog.SHOPS.size();
    }

    private static long expectedBarbers() {
        return DemoCatalog.SHOPS.stream().mapToLong(s -> s.barbers().size()).sum();
    }

    private static long expectedServices() {
        return DemoCatalog.SHOPS.stream().mapToLong(s -> s.tier().services.size()).sum();
    }

    private static long expectedShiftDays() {
        return DemoCatalog.SHOPS.stream().flatMap(s -> s.barbers().stream())
                .mapToLong(b -> b.shift().days().size()).sum();
    }

    /** One owner per shop, one account per barber, plus the customers. */
    private static long expectedAccounts() {
        return expectedShops() + expectedBarbers() + DemoCatalog.CUSTOMERS.size();
    }

    @Test
    void createsTheWholeDemoCatalog() {
        tx.executeWithoutResult(s -> seeder(DEMO_PASSWORD).run(null));

        assertThat(shops.count()).isEqualTo(expectedShops()).isGreaterThanOrEqualTo(15);
        assertThat(barbers.count()).isEqualTo(expectedBarbers());
        assertThat(services.count()).isEqualTo(expectedServices());
        assertThat(users.count()).isEqualTo(expectedAccounts());
        assertThat(shifts.count()).isEqualTo(expectedShiftDays());
        assertThat(breaks.count()).isEqualTo(expectedShiftDays());

        // Every shop got its details, in one of the three cities.
        assertThat(shops.findAll()).allSatisfy(shop -> {
            assertThat(shop.getCity()).isIn("Noida", "Delhi", "Gurugram");
            assertThat(shop.getArea()).isNotBlank();
            assertThat(shop.getAddress()).isNotBlank();
            assertThat(shop.getTagline()).isNotBlank();
        });
        assertThat(barbers.findAll()).allSatisfy(b -> assertThat(b.getSpecialty()).isNotBlank());

        UserAccount owner = users.findByEmail("meera@barberbook.local").orElseThrow();
        assertThat(owner.getRole()).isEqualTo(Role.OWNER);
        assertThat(passwordEncoder.matches(DEMO_PASSWORD, owner.getPasswordHash())).isTrue();
        assertThat(users.findByEmail("ravi@barberbook.local").orElseThrow().getRole()).isEqualTo(Role.CUSTOMER);
    }

    @Test
    void runningTwiceCreatesNothingNew() {
        tx.executeWithoutResult(s -> seeder(DEMO_PASSWORD).run(null));
        tx.executeWithoutResult(s -> seeder(DEMO_PASSWORD).run(null));

        assertThat(shops.count()).isEqualTo(expectedShops());
        assertThat(barbers.count()).isEqualTo(expectedBarbers());
        assertThat(services.count()).isEqualTo(expectedServices());
        assertThat(users.count()).isEqualTo(expectedAccounts());
        assertThat(shifts.count()).isEqualTo(expectedShiftDays());
    }

    /** A database seeded by the old 2-shop version keeps its rows (and ids), and gets the rest added. */
    @Test
    void upgradesAnOlderDemoDatabaseInPlace() {
        long[] ids = tx.execute(s -> {
            long meera = users.save(UserAccount.create("meera@barberbook.local", "old-hash", "Meera (Owner)",
                    Role.OWNER, clock.instant())).getId();
            long shopId = shops.save(Shop.create(meera, "Fade Factory", ZoneId.of("Asia/Kolkata"))).getId();
            long arjunUser = users.save(UserAccount.create("arjun@barberbook.local", "old-hash", "Arjun",
                    Role.BARBER, clock.instant())).getId();
            long arjun = barbers.save(Barber.create(shopId, arjunUser, "Arjun")).getId();
            services.save(ServiceOffering.create(shopId, "Haircut", 30, "Rs 300"));
            return new long[] {shopId, arjun};
        });

        tx.executeWithoutResult(s -> seeder(DEMO_PASSWORD).run(null));

        Shop fadeFactory = shops.findById(ids[0]).orElseThrow();
        assertThat(fadeFactory.getCity()).isEqualTo("Noida");
        assertThat(fadeFactory.getArea()).isEqualTo("Sector 18");
        Barber arjun = barbers.findById(ids[1]).orElseThrow();
        assertThat(arjun.getSpecialty()).isNotBlank();
        assertThat(shops.count()).isEqualTo(expectedShops());
        assertThat(barbers.count()).isEqualTo(expectedBarbers());
        assertThat(services.count()).isEqualTo(expectedServices()); // the old "Haircut" was kept, not duplicated
        // Existing accounts are never touched: Meera keeps her old password hash.
        assertThat(users.findByEmail("meera@barberbook.local").orElseThrow().getPasswordHash()).isEqualTo("old-hash");
    }

    @Test
    void refusesToRunWithoutADemoPassword() {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> seeder("").run(null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DEMO_PASSWORD");
        assertThat(users.count()).isZero();
    }
}
