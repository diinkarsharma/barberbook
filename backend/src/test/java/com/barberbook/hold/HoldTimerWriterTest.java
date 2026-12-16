package com.barberbook.hold;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * Unit tests with Mockito fakes: what the timer writer does, including when Redis is down.
 * A mock is a stand-in object whose answers the test scripts ("when X is called, throw").
 */
class HoldTimerWriterTest {

    private static final Instant NOW = Instant.parse("2030-01-14T04:00:00Z");

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final HoldTimerWriter writer = new HoldTimerWriter(redis, Clock.fixed(NOW, ZoneOffset.UTC));

    HoldTimerWriterTest() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void setsKeyWithRemainingTimeAsTtl() {
        writer.onHoldPlaced(new HoldPlaced(42, NOW.plus(Duration.ofMinutes(5))));

        verify(values).set("hold:42", "42", Duration.ofMinutes(5));
    }

    @Test
    void redisBeingDownDoesNotFailTheHold() {
        org.mockito.Mockito.doThrow(new RedisConnectionFailureException("Redis is down"))
                .when(values).set(anyString(), anyString(), any(Duration.class));

        assertThatCode(() -> writer.onHoldPlaced(new HoldPlaced(42, NOW.plus(Duration.ofMinutes(5)))))
                .doesNotThrowAnyException();
    }

    @Test
    void alreadyExpiredHoldGetsNoTimer() {
        writer.onHoldPlaced(new HoldPlaced(42, NOW.minusSeconds(1)));

        verify(values, never()).set(eq("hold:42"), anyString(), any(Duration.class));
    }
}
