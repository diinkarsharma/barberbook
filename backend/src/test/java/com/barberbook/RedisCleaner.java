package com.barberbook;

import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Empties the test Redis. Same rule as DatabaseCleaner: call it before AND after each test that writes. */
public final class RedisCleaner {

    private RedisCleaner() {
    }

    public static void flush(StringRedisTemplate redis) {
        try (RedisConnection connection = redis.getRequiredConnectionFactory().getConnection()) {
            connection.serverCommands().flushDb();
        }
    }
}
