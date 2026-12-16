package com.barberbook.shop;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.schedule.BarberShift;
import com.barberbook.schedule.BarberShiftRepository;
import com.barberbook.security.TokenService;
import com.barberbook.user.Role;
import com.barberbook.user.UserAccount;
import com.barberbook.user.UserAccountRepository;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class ShopApiTest {

    private static final Instant NOW = Instant.parse("2030-01-15T03:00:00Z");

    @Autowired MockMvcTester mvc;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired UserAccountRepository users;
    @Autowired ShopRepository shops;
    @Autowired BarberRepository barbers;
    @Autowired ServiceOfferingRepository services;
    @Autowired BarberShiftRepository shifts;

    long shopId;
    long leftBarberId;
    String customerToken;

    /** This test commits real rows, so it must leave the database empty for whichever test runs next. */
    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
    }

    @BeforeEach
    void createShops() {
        DatabaseCleaner.truncateAll(jdbc);
        long owner = users.save(UserAccount.create("owner@test.local", "h", "Owner", Role.OWNER, NOW)).getId();
        long customer = users.save(UserAccount.create("ravi@test.local", "h", "Ravi", Role.CUSTOMER, NOW)).getId();
        customerToken = tokens.issue(customer, Role.CUSTOMER, "Ravi").value();

        // Created out of alphabetical order on purpose, to prove the API sorts.
        shopId = shops.save(Shop.create(owner, "Zen Cuts", ZoneId.of("Asia/Kolkata"))).getId();
        shops.save(Shop.create(owner, "Alpha Barbers", ZoneId.of("Europe/London")));

        long vikram = barbers.save(Barber.create(shopId, newUser("v@test.local"), "Vikram")).getId();
        barbers.save(Barber.create(shopId, newUser("a@test.local"), "Arjun"));
        // Vikram works all day, every day, so he is "on shift" whenever the test runs. Arjun has no shifts.
        for (DayOfWeek day : DayOfWeek.values()) {
            shifts.save(BarberShift.create(vikram, day, LocalTime.MIDNIGHT, LocalTime.of(23, 59, 59)));
        }
        leftBarberId = barbers.save(Barber.create(shopId, newUser("l@test.local"), "Left The Shop")).getId();
        jdbc.update("UPDATE barbers SET active = false WHERE id = ?", leftBarberId);

        services.save(ServiceOffering.create(shopId, "Shave", 20, "Rs 120"));
        services.save(ServiceOffering.create(shopId, "Haircut", 30, "Rs 300"));
    }

    @Test
    void listsShopsSortedByNameWithTimezone() {
        MvcTestResult result = get("/api/v1/shops");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].name").asArray()
                .containsExactly("Alpha Barbers", "Zen Cuts");
        assertThat(result).bodyJson().extractingPath("$[0].timezone").isEqualTo("Europe/London");
    }

    @Test
    void shopCardsShowLocationPriceAndWhoIsWorkingNow() {
        tx.executeWithoutResult(t -> shops.findById(shopId).orElseThrow()
                .describe("Noida", "Sector 18", "Shop 1, Sector 18", "Fades."));
        MvcTestResult result = get("/api/v1/shops");
        assertThat(result).hasStatusOk();
        // $[1] = Zen Cuts (sorted by name)
        assertThat(result).bodyJson().extractingPath("$[1].city").isEqualTo("Noida");
        assertThat(result).bodyJson().extractingPath("$[1].area").isEqualTo("Sector 18");
        assertThat(result).bodyJson().extractingPath("$[1].tagline").isEqualTo("Fades.");
        assertThat(result).bodyJson().extractingPath("$[1].barberCount").isEqualTo(2);   // the inactive one is left out
        assertThat(result).bodyJson().extractingPath("$[1].serviceCount").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$[1].priceFrom").isEqualTo(120);  // "Rs 120" shave
        assertThat(result).bodyJson().extractingPath("$[1].barbersOnShift").isEqualTo(1); // Vikram, not Arjun
        assertThat(result).bodyJson().extractingPath("$[1].opensAt").isEqualTo("00:00");
        assertThat(result).bodyJson().extractingPath("$[1].closesAt").isEqualTo("23:59");
        // A shop with no barbers, services or details: zeros and nulls, not an error.
        assertThat(result).bodyJson().extractingPath("$[0].barberCount").isEqualTo(0);
        assertThat(result).bodyJson().extractingPath("$[0].priceFrom").isNull();
        assertThat(result).bodyJson().extractingPath("$[0].opensAt").isNull();
        assertThat(result).bodyJson().extractingPath("$[0].city").isNull();
    }

    @Test
    void getsOneShop() {
        assertThat(get("/api/v1/shops/" + shopId)).hasStatusOk()
                .bodyJson().extractingPath("$.name").isEqualTo("Zen Cuts");
    }

    @Test
    void listsOnlyActiveBarbersSortedByName() {
        MvcTestResult result = get("/api/v1/shops/" + shopId + "/barbers");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].displayName").asArray()
                .containsExactly("Arjun", "Vikram");
        assertThat(result).bodyText().doesNotContain("userId");
    }

    @Test
    void listsServicesWithDurationAndPrice() {
        MvcTestResult result = get("/api/v1/shops/" + shopId + "/services");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].name").asArray().containsExactly("Haircut", "Shave");
        assertThat(result).bodyJson().extractingPath("$[0].durationMinutes").isEqualTo(30);
        assertThat(result).bodyJson().extractingPath("$[0].priceDisplay").isEqualTo("Rs 300");
    }

    @Test
    void unknownShopIs404NotEmptyList() {
        for (String path : new String[] {"", "/barbers", "/services"}) {
            MvcTestResult result = get("/api/v1/shops/999999" + path);
            assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("NOT_FOUND");
        }
    }

    @Test
    void nonNumericShopIdIs400() {
        assertThat(get("/api/v1/shops/abc")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void requiresLogin() {
        assertThat(mvc.get().uri("/api/v1/shops")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken).exchange();
    }

    private long newUser(String email) {
        return users.save(UserAccount.create(email, "h", email, Role.BARBER, NOW)).getId();
    }
}
