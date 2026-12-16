package com.barberbook.hold;

import java.nio.charset.StandardCharsets;
import java.util.OptionalLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

/**
 * Path 1, fast: Redis publishes "__keyevent@0__:expired" with the key name as the message body
 * when a key's TTL runs out (Redis is started with notify-keyspace-events Ex).
 * Pub/sub is fire-and-forget: if we're not connected at that moment, the message is lost. That's fine,
 * because the sweeper is path 2.
 */
@Component
class HoldExpiryListener implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(HoldExpiryListener.class);

    private final HoldExpiryService expiry;

    HoldExpiryListener(HoldExpiryService expiry) {
        this.expiry = expiry;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String key = new String(message.getBody(), StandardCharsets.UTF_8);
        OptionalLong bookingId = HoldKeys.bookingIdOf(key);
        if (bookingId.isEmpty()) {
            return;                                         // some other key expired; not ours
        }
        try {
            expiry.expireIfDue(bookingId.getAsLong(), HoldExpiryService.Source.REDIS_EVENT);
        } catch (OptimisticLockingFailureException e) {
            log.debug("Hold {} changed concurrently (confirmed or already expired)", bookingId.getAsLong());
        } catch (RuntimeException e) {
            log.warn("Could not expire hold {} from Redis event; the sweeper will retry. Cause: {}",
                    bookingId.getAsLong(), e.toString());
        }
    }
}
