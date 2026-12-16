package com.barberbook.queue;

import com.barberbook.live.LiveUpdates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * After every committed queue change, pushes the WHOLE queue (with fresh wait times) to /topic/shops/{id}/queue.
 * Sending the full list, not just "ticket 7 changed", means a client can never get out of step:
 * the latest message is always the complete truth.
 */
@Component
class QueueBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(QueueBroadcaster.class);

    private final QueueService queueService;
    private final LiveUpdates live;

    QueueBroadcaster(QueueService queueService, LiveUpdates live) {
        this.queueService = queueService;
        this.live = live;
    }

    static String topic(long shopId) {
        return "/topic/shops/" + shopId + "/queue";
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onQueueChanged(QueueChanged event) {
        try {
            live.toTopic(topic(event.shopId()), queueService.view(event.shopId()));
        } catch (RuntimeException e) {
            log.warn("Could not broadcast queue of shop {}: {}", event.shopId(), e.toString());
        }
    }
}
