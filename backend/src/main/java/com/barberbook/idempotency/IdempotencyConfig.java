package com.barberbook.idempotency;

import com.barberbook.config.BarberBookProperties;
import com.barberbook.security.ProblemResponseWriter;
import java.time.Clock;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Registers the filter with an explicit position: after Spring Security (order -100), so the caller is known,
 * and before Spring MVC. Registering it here instead of with @Component also keeps it out of the
 * web-only @WebMvcTest slices, which have no database.
 */
@Configuration(proxyBeanMethods = false)
public class IdempotencyConfig {

    @Bean
    IdempotencyStore idempotencyStore(JdbcTemplate jdbc, BarberBookProperties properties) {
        return new IdempotencyStore(jdbc, properties.idempotency().retention(),
                properties.idempotency().inProgressTimeout());
    }

    @Bean
    FilterRegistrationBean<IdempotencyFilter> idempotencyFilter(IdempotencyStore store,
                                                                ProblemResponseWriter problems, Clock clock) {
        FilterRegistrationBean<IdempotencyFilter> registration =
                new FilterRegistrationBean<>(new IdempotencyFilter(store, problems, clock));
        registration.setOrder(Ordered.LOWEST_PRECEDENCE - 10);
        registration.addUrlPatterns("/api/v1/*");
        return registration;
    }
}
