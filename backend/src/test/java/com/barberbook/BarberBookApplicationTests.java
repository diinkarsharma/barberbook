package com.barberbook;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.config.BarberBookProperties;
import java.time.Duration;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@IntegrationTest
class BarberBookApplicationTests {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    BarberBookProperties properties;

    @Autowired
    RedisConnectionFactory redisConnectionFactory;

    @Test
    void healthIsUpAndIncludesDatabaseAndRedis() {
        assertThat(mvc.get().uri("/actuator/health"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status").isEqualTo("UP");

        assertThat(mvc.get().uri("/actuator/health"))
                .bodyJson()
                .extractingPath("$.components.db.status").isEqualTo("UP");

        assertThat(mvc.get().uri("/actuator/health"))
                .bodyJson()
                .extractingPath("$.components.redis.status").isEqualTo("UP");
    }

    @Test
    void readinessDependsOnTheDatabaseButNotOnRedis() {
        assertThat(mvc.get().uri("/actuator/health/readiness"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.components").asMap()
                .containsKeys("db", "readinessState")
                .doesNotContainKey("redis");
    }

    @Test
    void barberBookPropertiesAreBoundFromYaml() {
        assertThat(properties.holds().ttl()).isEqualTo(Duration.ofMinutes(5));
        assertThat(properties.holds().waitlistOfferTtl()).isEqualTo(Duration.ofMinutes(10));
        assertThat(properties.holds().maxActivePerCustomer()).isEqualTo(2);
        assertThat(properties.holds().sweepInterval()).isEqualTo(Duration.ofSeconds(30));
        assertThat(properties.idempotency().retention()).isEqualTo(Duration.ofHours(24));
        assertThat(properties.slots().step()).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void testRedisHasExpiryNotificationsEnabledLikeDockerCompose() {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            Properties config = connection.serverCommands().getConfig("notify-keyspace-events");
            assertThat(config.getProperty("notify-keyspace-events")).isEqualTo("xE");
        }
    }
}
