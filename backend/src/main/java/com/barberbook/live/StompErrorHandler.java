package com.barberbook.live;

import java.nio.charset.StandardCharsets;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

/**
 * Turns a refused frame into a STOMP ERROR frame with a short, fixed message ("UNAUTHORIZED" or "FORBIDDEN"),
 * the WebSocket version of 401 and 403. Never puts exception text in the frame. After an ERROR the server
 * closes the connection, as the STOMP rules say.
 */
class StompErrorHandler extends StompSubProtocolErrorHandler {

    @Override
    public Message<byte[]> handleClientMessageProcessingError(Message<byte[]> clientMessage, Throwable ex) {
        String code = rootIs(ex, AuthenticationException.class) ? "UNAUTHORIZED"
                : rootIs(ex, AccessDeniedException.class) ? "FORBIDDEN"
                : "ERROR";
        StompHeaderAccessor error = StompHeaderAccessor.create(StompCommand.ERROR);
        error.setMessage(code);
        error.setLeaveMutable(true);
        MessageHeaders headers = error.getMessageHeaders();
        return MessageBuilder.createMessage(code.getBytes(StandardCharsets.UTF_8), headers);
    }

    private static boolean rootIs(Throwable ex, Class<? extends Throwable> type) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }
}
