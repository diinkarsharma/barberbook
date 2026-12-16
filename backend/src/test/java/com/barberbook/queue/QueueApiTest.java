package com.barberbook.queue;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.live.StompRecorder;
import com.barberbook.security.TokenService;
import com.barberbook.user.Role;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * The walk-in queue against the real clock: Arjun and Bala work 00:00-23:59 every day, so they're always
 * "on shift now" (except in the last minute before midnight). Haircut 30 min, Beard 15 min.
 */
@IntegrationTest
class QueueApiTest {

    @Value("${local.server.port}") int port;
    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;

    long shop;
    long otherShop;
    long arjun;
    long bala;
    long haircut;
    long beard;
    final Map<String, String> token = new HashMap<>();

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        long meera = user("meera", "OWNER", "Meera", Role.OWNER);
        long kiran = user("kiran", "OWNER", "Kiran", Role.OWNER);
        shop = jdbc.queryForObject("INSERT INTO shops (owner_id, name) VALUES (?, 'Fade Factory') RETURNING id",
                Long.class, meera);
        otherShop = jdbc.queryForObject("INSERT INTO shops (owner_id, name) VALUES (?, 'Kings Cuts') RETURNING id",
                Long.class, kiran);
        arjun = barber(shop, user("arjun", "BARBER", "Arjun", Role.BARBER), "Arjun");
        bala = barber(shop, user("bala", "BARBER", "Bala", Role.BARBER), "Bala");
        barber(otherShop, user("chetan", "BARBER", "Chetan", Role.BARBER), "Chetan");
        haircut = service(shop, "Haircut", 30);
        beard = service(shop, "Beard Trim", 15);
        for (long b : new long[] {arjun, bala}) {
            for (int day = 1; day <= 7; day++) {
                jdbc.update("INSERT INTO barber_shifts (barber_id, day_of_week, start_time, end_time) "
                        + "VALUES (?, ?, '00:00', '23:59')", b, day);
            }
        }
        user("ravi", "CUSTOMER", "Ravi Kumar", Role.CUSTOMER);
        user("priya", "CUSTOMER", "Priya Shah", Role.CUSTOMER);
        user("sam", "CUSTOMER", "Sam", Role.CUSTOMER);
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
    }

    // ----- joining and the wait-time formula -----

    @Test
    void joiningGivesTicketsShortNamesAndFormulaWaitTimes() {
        MvcTestResult first = join("ravi", haircut);
        assertThat(first).hasStatus(HttpStatus.CREATED);
        assertThat(first).bodyJson().extractingPath("$.ticket").isEqualTo(1);
        join("priya", beard);
        MvcTestResult third = join("sam", haircut);

        assertThat(third).bodyJson().extractingPath("$.queue.barbersOnShift").isEqualTo(2);
        assertThat(third).bodyJson().extractingPath("$.queue.entries[*].displayName").asArray()
                .containsExactly("Ravi K.", "Priya S.", "Sam");
        // Both barbers free: 0 + 0/2, 0 + 30/2, 0 + 45/2 = 22.5 -> 23
        assertThat(third).bodyJson().extractingPath("$.queue.entries[*].estimatedWaitMinutes").asArray()
                .containsExactly(0, 15, 23);
    }

    @Test
    void seatingSomeoneUpdatesTheEstimates() {
        long ravi = entryId(join("ravi", haircut));
        join("priya", beard);
        join("sam", haircut);

        MvcTestResult view = status("arjun", ravi, "IN_CHAIR", null);

        assertThat(view).hasStatusOk();
        assertThat(view).bodyJson().extractingPath("$.entries[0].status").isEqualTo("IN_CHAIR");
        assertThat(view).bodyJson().extractingPath("$.entries[0].barberName").isEqualTo("Arjun");
        assertThat(view).bodyJson().extractingPath("$.entries[0].estimatedWaitMinutes").isNull();
        // Bala still free -> first chair in 0 min. Priya: 0; Sam: 0 + 15/2 = 7.5 -> 8
        assertThat(view).bodyJson().extractingPath("$.entries[1].estimatedWaitMinutes").isEqualTo(0);
        assertThat(view).bodyJson().extractingPath("$.entries[2].estimatedWaitMinutes").isEqualTo(8);
    }

    @Test
    void oneCustomerPerChairAndBothBusyMeansWaitingForTheFirstChair() {
        long ravi = entryId(join("ravi", haircut));
        long priya = entryId(join("priya", beard));
        join("sam", haircut);
        status("arjun", ravi, "IN_CHAIR", null);

        MvcTestResult busy = status("arjun", priya, "IN_CHAIR", null);
        assertThat(busy).hasStatus(HttpStatus.CONFLICT);
        assertThat(busy).bodyJson().extractingPath("$.code").isEqualTo("BARBER_BUSY");

        MvcTestResult view = status("bala", priya, "IN_CHAIR", null);
        // Arjun free in ~30 min, Bala in ~15 min -> Sam waits for Bala: 15.
        assertThat(view).bodyJson().extractingPath("$.entries[2].estimatedWaitMinutes").isEqualTo(15);
    }

    @Test
    void doneAndLeftRemovePeopleFromTheQueue() {
        long ravi = entryId(join("ravi", haircut));
        long priya = entryId(join("priya", beard));
        status("arjun", ravi, "IN_CHAIR", null);

        assertThat(status("arjun", ravi, "DONE", null)).bodyJson()
                .extractingPath("$.entries[*].entryId").asArray().containsExactly((int) priya);
        assertThat(status("arjun", priya, "LEFT", null)).bodyJson()
                .extractingPath("$.entries").asArray().isEmpty();
    }

    @Test
    void illegalMovesAre409() {
        long ravi = entryId(join("ravi", haircut));

        MvcTestResult doneWhileWaiting = status("arjun", ravi, "DONE", null);
        assertThat(doneWhileWaiting).hasStatus(HttpStatus.CONFLICT);
        assertThat(doneWhileWaiting).bodyJson().extractingPath("$.code").isEqualTo("QUEUE_STATE_CONFLICT");
        assertThat(status("arjun", ravi, "WAITING", null)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void joiningTwiceIsRefusedButYouCanComeBackLater() {
        long ravi = entryId(join("ravi", haircut));

        MvcTestResult again = join("ravi", beard);
        assertThat(again).hasStatus(HttpStatus.CONFLICT);
        assertThat(again).bodyJson().extractingPath("$.code").isEqualTo("ALREADY_IN_QUEUE");

        status("arjun", ravi, "IN_CHAIR", null);
        status("arjun", ravi, "DONE", null);
        assertThat(join("ravi", beard)).hasStatus(HttpStatus.CREATED)
                .bodyJson().extractingPath("$.ticket").isEqualTo(2);
    }

    @Test
    void joinChecks() {
        long otherShopService = service(otherShop, "Shave", 20);
        assertThat(join("ravi", otherShopService)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.post().uri("/api/v1/shops/" + shop + "/queue")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get("arjun"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"serviceId\": " + haircut + "}"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    // ----- who may move people along -----

    @Test
    void onlyStaffOfThisShopCanChangeStatusAndOwnersMustNameTheBarber() {
        long ravi = entryId(join("ravi", haircut));

        assertThat(status("priya", ravi, "IN_CHAIR", null)).hasStatus(HttpStatus.FORBIDDEN);    // customer
        assertThat(status("chetan", ravi, "IN_CHAIR", null)).hasStatus(HttpStatus.FORBIDDEN);   // other shop's barber
        assertThat(status("kiran", ravi, "IN_CHAIR", arjun)).hasStatus(HttpStatus.FORBIDDEN);   // other shop's owner
        assertThat(status("meera", ravi, "IN_CHAIR", null)).hasStatus(HttpStatus.BAD_REQUEST);  // owner, no barber
        assertThat(status("meera", ravi, "IN_CHAIR", bala)).hasStatusOk()
                .bodyJson().extractingPath("$.entries[0].barberName").isEqualTo("Bala");
    }

    @Test
    void nobodyOnShiftMeansNoEstimate() {
        jdbc.update("DELETE FROM barber_shifts");

        MvcTestResult joined = join("ravi", haircut);

        assertThat(joined).bodyJson().extractingPath("$.queue.barbersOnShift").isEqualTo(0);
        assertThat(joined).bodyJson().extractingPath("$.queue.entries[0].estimatedWaitMinutes").isNull();
    }

    // ----- live push and concurrency -----

    @Test
    void everyChangeIsBroadcastToTheShopTopic() throws Exception {
        WebSocketStompClient client = StompRecorder.newClient();
        StompRecorder screen = new StompRecorder();
        StompSession session = client.connectAsync("ws://127.0.0.1:" + port + "/ws", new WebSocketHttpHeaders(),
                StompRecorder.bearer(token.get("sam")), screen).get(5, TimeUnit.SECONDS);
        session.subscribe("/topic/shops/" + shop + "/queue", screen);
        Thread.sleep(300);

        long ravi = entryId(join("ravi", haircut));
        Map<String, Object> afterJoin = screen.messages.poll(5, TimeUnit.SECONDS);
        status("arjun", ravi, "IN_CHAIR", null);
        Map<String, Object> afterSeat = screen.messages.poll(5, TimeUnit.SECONDS);

        assertThat(afterJoin).isNotNull();
        assertThat(JsonPath.<List<String>>read(afterJoin, "$.entries[*].status")).containsExactly("WAITING");
        assertThat(afterSeat).isNotNull();
        assertThat(JsonPath.<List<String>>read(afterSeat, "$.entries[*].status")).containsExactly("IN_CHAIR");
        client.stop();
    }

    @Test
    void twentySimultaneousJoinsGetTwentyDifferentTickets() throws Exception {
        int people = 20;
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < people; i++) {
            user("walkin" + i, "CUSTOMER", "Walk In " + i, Role.CUSTOMER);
            tokens.add(token.get("walkin" + i));
        }
        HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        CountDownLatch ready = new CountDownLatch(people);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (String t : tokens) {
                HttpRequest request = HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + port + "/api/v1/shops/" + shop + "/queue"))
                        .header("Authorization", "Bearer " + t)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"serviceId\": " + haircut + "}"))
                        .build();
                futures.add(threads.submit(() -> {
                    ready.countDown();
                    go.await();
                    HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                    assertThat(response.statusCode()).isEqualTo(201);
                    return JsonPath.read(response.body(), "$.ticket");
                }));
            }
            ready.await();
            go.countDown();
            List<Integer> tickets = new ArrayList<>();
            for (Future<Integer> f : futures) {
                tickets.add(f.get());
            }
            System.out.printf("%n[QueueApiTest] %d simultaneous joins -> tickets %s%n%n", people,
                    tickets.stream().sorted().toList());
            assertThat(tickets).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(
                    java.util.stream.IntStream.rangeClosed(1, people).boxed().toList());
        }
    }

    // ----- helpers -----

    private MvcTestResult join(String who, long serviceId) {
        return mvc.post().uri("/api/v1/shops/" + shop + "/queue")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get(who))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"serviceId\": " + serviceId + "}")
                .exchange();
    }

    private MvcTestResult status(String who, long entryId, String status, Long barberId) {
        return mvc.post().uri("/api/v1/shops/" + shop + "/queue/" + entryId + "/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get(who))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"" + status + "\", \"barberId\": " + barberId + "}")
                .exchange();
    }

    private static long entryId(MvcTestResult result) {
        String json = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(json, "$.entryId")).longValue();
    }

    private long user(String handle, String role, String name, Role tokenRole) {
        long id = jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) VALUES (?, 'x', ?, ?) "
                + "RETURNING id", Long.class, handle + "@test.local", name, role);
        token.put(handle, tokens.issue(id, tokenRole, name).value());
        return id;
    }

    private long barber(long shopId, long userId, String name) {
        return jdbc.queryForObject("INSERT INTO barbers (shop_id, user_id, display_name) VALUES (?, ?, ?) RETURNING id",
                Long.class, shopId, userId, name);
    }

    private long service(long shopId, String name, int minutes) {
        return jdbc.queryForObject("INSERT INTO services (shop_id, name, duration_minutes, price_display) "
                + "VALUES (?, ?, ?, 'Rs 100') RETURNING id", Long.class, shopId, name, minutes);
    }
}
