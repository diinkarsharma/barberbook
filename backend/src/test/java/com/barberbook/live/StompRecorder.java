package com.barberbook.live;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import org.springframework.messaging.converter.ByteArrayMessageConverter;
import org.springframework.messaging.converter.CompositeMessageConverter;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * Test helper: collects what the server sends over STOMP.
 * MESSAGE payloads arrive as JSON maps; ERROR frames as their "message" header ("UNAUTHORIZED", "FORBIDDEN").
 */
public class StompRecorder extends StompSessionHandlerAdapter implements StompFrameHandler {

    public final BlockingQueue<Map<String, Object>> messages = new LinkedBlockingQueue<>();
    public final BlockingQueue<String> errors = new LinkedBlockingQueue<>();
    public volatile boolean connected;

    /** A STOMP client that reads ERROR bodies as raw bytes and MESSAGE bodies as JSON. */
    public static WebSocketStompClient newClient() {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new CompositeMessageConverter(
                List.of(new ByteArrayMessageConverter(), new JacksonJsonMessageConverter())));
        return client;
    }

    public static StompHeaders bearer(String token) {
        StompHeaders headers = new StompHeaders();
        headers.add("Authorization", "Bearer " + token);
        return headers;
    }

    @Override
    public void afterConnected(StompSession session, StompHeaders connectedHeaders) {
        connected = true;
    }

    @Override
    public Type getPayloadType(StompHeaders headers) {
        return isError(headers) ? byte[].class : Map.class;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void handleFrame(StompHeaders headers, Object payload) {
        if (isError(headers)) {
            errors.add(headers.getFirst("message"));
        } else if (payload instanceof Map<?, ?> map) {
            messages.add((Map<String, Object>) map);
        }
    }

    @Override
    public void handleException(StompSession s, StompCommand c, StompHeaders h, byte[] payload, Throwable e) {
        errors.add("CLIENT_EXCEPTION " + e);
    }

    @Override
    public void handleTransportError(StompSession session, Throwable exception) {
        // The server closes the socket after an ERROR frame; that's expected, not a new error.
    }

    private static boolean isError(StompHeaders headers) {
        return headers.getFirst("message") != null && !headers.containsKey("subscription");
    }
}
