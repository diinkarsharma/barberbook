package com.barberbook.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One shared Clock. Code asks the clock for "now" instead of calling Instant.now() directly,
 * so tests can replace it with a fixed or moving clock (holds, expiry, tokens).
 */
@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
