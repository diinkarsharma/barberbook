package com.barberbook.shop;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.security.TokenService;
import com.barberbook.user.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@IntegrationTest
class StaffApiTest {

    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;

    long meera;
    long arjunUser;
    long ravi;
    long arjun;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        meera = user("meera", "OWNER");
        arjunUser = user("arjun", "BARBER");
        ravi = user("ravi", "CUSTOMER");
        long zen = shop(meera, "Zen Cuts");
        shop(meera, "Alpha Barbers");
        arjun = jdbc.queryForObject("INSERT INTO barbers (shop_id, user_id, display_name) VALUES (?, ?, 'Arjun') "
                + "RETURNING id", Long.class, zen, arjunUser);
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
    }

    @Test
    void barberGetsOwnBarberRecordAndShop() {
        MvcTestResult result = me(tokens.issue(arjunUser, Role.BARBER, "Arjun").value());

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.barber.id").isEqualTo((int) arjun);
        assertThat(result).bodyJson().extractingPath("$.shops[*].name").asArray().containsExactly("Zen Cuts");
    }

    @Test
    void ownerGetsOwnedShopsSortedAndNoBarber() {
        MvcTestResult result = me(tokens.issue(meera, Role.OWNER, "Meera").value());

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.barber").isNull();
        assertThat(result).bodyJson().extractingPath("$.shops[*].name").asArray()
                .containsExactly("Alpha Barbers", "Zen Cuts");
    }

    @Test
    void customersAreRefused() {
        assertThat(me(tokens.issue(ravi, Role.CUSTOMER, "Ravi").value())).hasStatus(HttpStatus.FORBIDDEN);
    }

    private MvcTestResult me(String token) {
        return mvc.get().uri("/api/v1/staff/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private long user(String handle, String role) {
        return jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) VALUES (?, 'x', ?, ?) "
                + "RETURNING id", Long.class, handle + "@test.local", handle, role);
    }

    private long shop(long owner, String name) {
        return jdbc.queryForObject("INSERT INTO shops (owner_id, name) VALUES (?, ?) RETURNING id", Long.class, owner, name);
    }
}
