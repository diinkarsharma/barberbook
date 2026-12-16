package com.barberbook.queue;

/** Your entry id and ticket (so the app can highlight you in the broadcast list), plus the queue right now. */
public record JoinQueueResponse(long entryId, int ticket, QueueView queue) {
}
