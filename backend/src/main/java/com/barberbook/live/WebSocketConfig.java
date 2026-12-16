package com.barberbook.live;

import com.barberbook.config.BarberBookProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * STOMP over WebSocket.
 * <pre>
 *   ws://host/ws                  the one WebSocket endpoint
 *   /topic/shops/{id}/queue       broadcast channel: everyone subscribed hears it
 *   /user/queue/bookings          private channel: Spring routes it to the sessions of ONE user
 * </pre>
 * The broker is Spring's simple in-memory broker: fine for one app instance. With several instances,
 * a message sent on instance A wouldn't reach users connected to instance B; the fix then is an external
 * broker (RabbitMQ with the STOMP plugin) via enableStompBrokerRelay, or Redis pub/sub between instances.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final BarberBookProperties properties;
    private final StompAuthInterceptor stompAuthInterceptor;

    WebSocketConfig(BarberBookProperties properties, StompAuthInterceptor stompAuthInterceptor) {
        this.properties = properties;
        this.stompAuthInterceptor = stompAuthInterceptor;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                // Browsers send an Origin header on the handshake; only our own web app may connect.
                .setAllowedOriginPatterns(properties.web().allowedOrigins().toArray(String[]::new));
        registry.setErrorHandler(new StompErrorHandler());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(stompAuthInterceptor);
    }
}
