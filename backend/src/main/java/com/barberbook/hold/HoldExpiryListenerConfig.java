package com.barberbook.hold;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * Subscribes to key-expiry events in every Redis database ("__keyevent@*__:expired").
 * We deliberately don't use Spring's KeyExpirationEventMessageListener: it tries to run
 * CONFIG SET notify-keyspace-events at startup, which managed Redis services often forbid.
 * Our Redis is started with the setting instead (docker-compose.yml, TestcontainersConfiguration).
 * If Redis is down, the container keeps retrying the subscription in the background; the app still runs.
 */
@Configuration(proxyBeanMethods = false)
class HoldExpiryListenerConfig {

    static final String EXPIRED_EVENTS = "__keyevent@*__:expired";

    @Bean
    RedisMessageListenerContainer holdExpiryListenerContainer(RedisConnectionFactory connectionFactory,
                                                              HoldExpiryListener listener) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(listener, new PatternTopic(EXPIRED_EVENTS));
        return container;
    }
}
