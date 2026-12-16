package com.barberbook.queue;

/** Published inside every queue change; after commit the whole queue is re-broadcast. */
public record QueueChanged(long shopId) {
}
