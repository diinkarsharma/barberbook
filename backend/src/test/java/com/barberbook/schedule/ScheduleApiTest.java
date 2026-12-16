package com.barberbook.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.security.TokenService;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import com.barberbook.user.Role;
import com.barberbook.user.UserAccount;
import com.barberbook.user.UserAccountRepository;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Two shops:
 *   Fade Factory, owned by Meera, barbers Arjun and Bala
 *   Kings Cuts,   owned by Kiran, barber Chetan
 * plus customer Ravi.
 */
@IntegrationTest
class ScheduleApiTest {

    private static final Instant NOW = Instant.parse("2030-01-15T03:00:00Z");
    private static final String MONDAY_9_TO_13 = """
            {"dayOfWeek": "MONDAY", "startTime": "09:00", "endTime": "13:00"}""";

    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired UserAccountRepository users;
    @Autowired ShopRepository shops;
    @Autowired BarberRepository barbers;

    long arjun;
    long bala;
    long chetan;
    String arjunToken;
    String balaToken;
    String meeraToken;
    String kiranToken;
    String raviToken;

    @BeforeEach
    void createTwoShops() {
        DatabaseCleaner.truncateAll(jdbc);
        long meeraId = user("meera", Role.OWNER);
        long kiranId = user("kiran", Role.OWNER);
        long arjunUser = user("arjun", Role.BARBER);
        long balaUser = user("bala", Role.BARBER);
        long chetanUser = user("chetan", Role.BARBER);
        long raviId = user("ravi", Role.CUSTOMER);

        long fadeFactory = shops.save(Shop.create(meeraId, "Fade Factory", Shop.DEFAULT_TIMEZONE)).getId();
        long kingsCuts = shops.save(Shop.create(kiranId, "Kings Cuts", Shop.DEFAULT_TIMEZONE)).getId();
        arjun = barbers.save(Barber.create(fadeFactory, arjunUser, "Arjun")).getId();
        bala = barbers.save(Barber.create(fadeFactory, balaUser, "Bala")).getId();
        chetan = barbers.save(Barber.create(kingsCuts, chetanUser, "Chetan")).getId();

        meeraToken = tokens.issue(meeraId, Role.OWNER, "Meera").value();
        kiranToken = tokens.issue(kiranId, Role.OWNER, "Kiran").value();
        arjunToken = tokens.issue(arjunUser, Role.BARBER, "Arjun").value();
        balaToken = tokens.issue(balaUser, Role.BARBER, "Bala").value();
        raviToken = tokens.issue(raviId, Role.CUSTOMER, "Ravi").value();
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
    }

    // ----- the spec's auth test: customer can't edit shifts; barber can -----

    @Test
    void customerCannotEditShifts() {
        MvcTestResult result = post(raviToken, "/api/v1/barbers/" + arjun + "/shifts", MONDAY_9_TO_13);

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("FORBIDDEN");
        assertThat(countRows("barber_shifts")).isZero();
    }

    @Test
    void barberCanAddOwnShift() {
        MvcTestResult result = post(arjunToken, "/api/v1/barbers/" + arjun + "/shifts", MONDAY_9_TO_13);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.dayOfWeek").isEqualTo("MONDAY");
        assertThat(result).bodyJson().extractingPath("$.startTime").asString().startsWith("09:00");
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION))
                .isEqualTo("/api/v1/barbers/" + arjun + "/shifts/" + idOf(result));
        assertThat(get(arjunToken, "/api/v1/barbers/" + arjun + "/shifts"))
                .bodyJson().extractingPath("$.length()").isEqualTo(1);
    }

    // ----- ownership (gate 2) -----

    @Test
    void barberCannotEditAnotherBarber() {
        assertThat(post(arjunToken, "/api/v1/barbers/" + bala + "/shifts", MONDAY_9_TO_13))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(arjunToken, "/api/v1/barbers/" + bala + "/shifts")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void ownerCanEditBarbersInOwnShop() {
        assertThat(post(meeraToken, "/api/v1/barbers/" + arjun + "/shifts", MONDAY_9_TO_13))
                .hasStatus(HttpStatus.CREATED);
        assertThat(post(meeraToken, "/api/v1/barbers/" + bala + "/shifts", MONDAY_9_TO_13))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void ownerCannotEditBarbersInAnotherShop() {
        assertThat(post(kiranToken, "/api/v1/barbers/" + arjun + "/shifts", MONDAY_9_TO_13))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(meeraToken, "/api/v1/barbers/" + chetan + "/shifts", MONDAY_9_TO_13))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void cannotReachAnotherBarbersShiftThroughOwnUrl() {
        long balasShift = idOf(post(balaToken, "/api/v1/barbers/" + bala + "/shifts", MONDAY_9_TO_13));

        // Arjun uses HIS barber id in the URL (passes gate 2) but Bala's shift id.
        String sneaky = "/api/v1/barbers/" + arjun + "/shifts/" + balasShift;
        assertThat(put(arjunToken, sneaky, """
                {"dayOfWeek": "MONDAY", "startTime": "05:00", "endTime": "06:00"}"""))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(delete(arjunToken, sneaky)).hasStatus(HttpStatus.NOT_FOUND);

        String stillThere = jdbc.queryForObject("SELECT start_time::text FROM barber_shifts WHERE id = ?",
                String.class, balasShift);
        assertThat(stillThere).isEqualTo("09:00:00");
    }

    @Test
    void unknownBarberIs404AndNoTokenIs401() {
        assertThat(get(meeraToken, "/api/v1/barbers/999999/shifts")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri("/api/v1/barbers/" + arjun + "/shifts")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    // ----- rules on the data -----

    @Test
    void overlappingShiftOnSameDayIs409ButTouchingIsFine() {
        String url = "/api/v1/barbers/" + arjun + "/shifts";
        post(arjunToken, url, MONDAY_9_TO_13);

        MvcTestResult overlap = post(arjunToken, url, """
                {"dayOfWeek": "MONDAY", "startTime": "12:00", "endTime": "15:00"}""");
        assertThat(overlap).hasStatus(HttpStatus.CONFLICT);
        assertThat(overlap).bodyJson().extractingPath("$.code").isEqualTo("SCHEDULE_OVERLAP");

        assertThat(post(arjunToken, url, """
                {"dayOfWeek": "MONDAY", "startTime": "13:00", "endTime": "18:00"}"""))
                .hasStatus(HttpStatus.CREATED);
        assertThat(post(arjunToken, url, """
                {"dayOfWeek": "TUESDAY", "startTime": "12:00", "endTime": "15:00"}"""))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void updateChangesTimesAndDoesNotClashWithItself() {
        String url = "/api/v1/barbers/" + arjun + "/shifts";
        long id = idOf(post(arjunToken, url, MONDAY_9_TO_13));

        MvcTestResult result = put(arjunToken, url + "/" + id, """
                {"dayOfWeek": "MONDAY", "startTime": "10:00", "endTime": "14:00"}""");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.endTime").asString().startsWith("14:00");
    }

    @Test
    void deleteRemovesShift() {
        String url = "/api/v1/barbers/" + arjun + "/shifts";
        long id = idOf(post(arjunToken, url, MONDAY_9_TO_13));

        assertThat(delete(arjunToken, url + "/" + id)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(delete(arjunToken, url + "/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(countRows("barber_shifts")).isZero();
    }

    @Test
    void endBeforeStartIs400() {
        MvcTestResult result = post(arjunToken, "/api/v1/barbers/" + arjun + "/shifts", """
                {"dayOfWeek": "MONDAY", "startTime": "18:00", "endTime": "09:00"}""");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo("timeRangeValid");
    }

    @Test
    void unknownDayNameIs400() {
        assertThat(post(arjunToken, "/api/v1/barbers/" + arjun + "/shifts", """
                {"dayOfWeek": "FUNDAY", "startTime": "09:00", "endTime": "13:00"}"""))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void breaksWorkLikeShifts() {
        String url = "/api/v1/barbers/" + arjun + "/breaks";
        long id = idOf(post(arjunToken, url, """
                {"dayOfWeek": "MONDAY", "startTime": "13:30", "endTime": "14:15"}"""));

        assertThat(get(arjunToken, url)).bodyJson().extractingPath("$[0].id").isEqualTo((int) id);
        assertThat(post(raviToken, url, MONDAY_9_TO_13)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(delete(arjunToken, url + "/" + id)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void timeOffCrudAndValidation() {
        String url = "/api/v1/barbers/" + arjun + "/time-off";
        MvcTestResult created = post(arjunToken, url, """
                {"startAt": "2030-01-20T04:30:00Z", "endAt": "2030-01-20T12:30:00Z"}""");
        assertThat(created).hasStatus(HttpStatus.CREATED);
        assertThat(created).bodyJson().extractingPath("$.startAt").isEqualTo("2030-01-20T04:30:00Z");
        long id = idOf(created);

        assertThat(put(arjunToken, url + "/" + id, """
                {"startAt": "2030-01-20T04:30:00Z", "endAt": "2030-01-21T04:30:00Z"}"""))
                .hasStatusOk().bodyJson().extractingPath("$.endAt").isEqualTo("2030-01-21T04:30:00Z");

        assertThat(post(arjunToken, url, """
                {"startAt": "2030-01-20T12:00:00Z", "endAt": "2030-01-20T10:00:00Z"}"""))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(post(balaToken, url, """
                {"startAt": "2030-01-20T04:30:00Z", "endAt": "2030-01-20T12:30:00Z"}"""))
                .hasStatus(HttpStatus.FORBIDDEN);

        assertThat(delete(arjunToken, url + "/" + id)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(countRows("barber_time_off")).isZero();
    }

    // ----- helpers -----

    private long user(String handle, Role role) {
        return users.save(UserAccount.create(handle + "@test.local", "h", handle, role, NOW)).getId();
    }

    private MvcTestResult get(String token, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private MvcTestResult post(String token, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult put(String token, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult delete(String token, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private static long idOf(MvcTestResult result) {
        String body = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private int countRows(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
