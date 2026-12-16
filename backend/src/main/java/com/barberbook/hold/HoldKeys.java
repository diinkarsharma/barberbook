package com.barberbook.hold;

import java.util.OptionalLong;

/** Redis key format for hold timers: "hold:{bookingId}". One place, so writer and listener agree. */
public final class HoldKeys {

    public static final String PREFIX = "hold:";

    private HoldKeys() {
    }

    public static String forBooking(long bookingId) {
        return PREFIX + bookingId;
    }

    /** "hold:42" -> 42. Anything else (other keys in Redis) -> empty. */
    public static OptionalLong bookingIdOf(String key) {
        if (key == null || !key.startsWith(PREFIX)) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of(Long.parseLong(key.substring(PREFIX.length())));
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }
}
