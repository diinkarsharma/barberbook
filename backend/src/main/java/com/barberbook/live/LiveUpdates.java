package com.barberbook.live;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * The one way features push live messages. A push is a courtesy: if it fails (nobody connected, broker
 * hiccup), it is logged and the request or job carries on. The REST API stays the source of truth;
 * a client that missed a push simply reloads.
 */
@Component
public class LiveUpdates {

    private static final Logger log = LoggerFactory.getLogger(LiveUpdates.class);

    private final SimpMessagingTemplate messaging;

    public LiveUpdates(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    /**
     * Private message to every open session of one user. {@code queue} like "/queue/bookings";
     * the user subscribes to "/user/queue/bookings". The user name is the JWT subject, i.e. the user id.
     */
    public void toUser(long userId, String queue, Object payload) {
        try {
            messaging.convertAndSendToUser(Long.toString(userId), queue, payload);
        } catch (RuntimeException e) {
            log.warn("Live update to user {} on {} failed: {}", userId, queue, e.toString());
        }
    }

    /** Broadcast to everyone subscribed to {@code topic}, like "/topic/shops/3/queue". */
    public void toTopic(String topic, Object payload) {
        try {
            messaging.convertAndSend(topic, payload);
        } catch (RuntimeException e) {
            log.warn("Live update on {} failed: {}", topic, e.toString());
        }
    }
}
