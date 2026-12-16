package com.barberbook.live;

import java.security.Principal;
import java.util.regex.Pattern;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.stereotype.Component;

/**
 * Security for every frame a client sends over the WebSocket. Default: DENY.
 * <ul>
 *   <li>CONNECT: must carry "Authorization: Bearer &lt;jwt&gt;"; checked with the SAME JwtDecoder as the REST API
 *       (signature, algorithm, expiry, issuer). The user becomes the session's principal; its name is the user id.</li>
 *   <li>SUBSCRIBE: only to an allow-listed channel:
 *       "/user/queue/..." (your own private channel) or "/topic/shops/{id}/queue" (a shop's public walk-in queue).</li>
 *   <li>SEND: refused. Clients only listen; all changes go through the REST API, with its validation and checks.</li>
 * </ul>
 */
@Component
class StompAuthInterceptor implements ChannelInterceptor {

    private static final String BEARER = "Bearer ";
    private static final Pattern OWN_QUEUE = Pattern.compile("^/user/queue/[a-z-]+$");
    private static final Pattern SHOP_QUEUE = Pattern.compile("^/topic/shops/\\d+/queue$");

    private final JwtDecoder jwtDecoder;
    private final JwtAuthenticationConverter jwtAuthenticationConverter;

    StompAuthInterceptor(JwtDecoder jwtDecoder, JwtAuthenticationConverter jwtAuthenticationConverter) {
        this.jwtDecoder = jwtDecoder;
        this.jwtAuthenticationConverter = jwtAuthenticationConverter;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;                                   // heartbeats and internal messages
        }
        StompCommand command = accessor.getCommand();
        switch (command) {
            case CONNECT -> accessor.setUser(authenticate(accessor.getFirstNativeHeader("Authorization")));
            case SUBSCRIBE -> requireAllowedSubscription(accessor.getUser(), accessor.getDestination());
            case SEND -> throw new AccessDeniedException("Clients may not send messages");
            default -> {
                // UNSUBSCRIBE, DISCONNECT, ACK, NACK: harmless
            }
        }
        return message;
    }

    private AbstractAuthenticationToken authenticate(String authorization) {
        if (authorization == null || !authorization.startsWith(BEARER)) {
            throw new BadCredentialsException("Missing bearer token in CONNECT");
        }
        try {
            Jwt jwt = jwtDecoder.decode(authorization.substring(BEARER.length()));
            return jwtAuthenticationConverter.convert(jwt);
        } catch (JwtException e) {
            throw new BadCredentialsException("Invalid token in CONNECT", e);
        }
    }

    private static void requireAllowedSubscription(Principal user, String destination) {
        if (user == null) {
            throw new AccessDeniedException("Not authenticated");
        }
        if (destination == null
                || !(OWN_QUEUE.matcher(destination).matches() || SHOP_QUEUE.matcher(destination).matches())) {
            throw new AccessDeniedException("Subscription not allowed: " + destination);
        }
    }
}
