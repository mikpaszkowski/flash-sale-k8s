package io.github.mikpaszkowski.flashsale.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Bilety na miejsca z zamówienia zostały wystawione. */
public record TicketIssued(UUID messageId, Instant occurredAt, UUID orderId, long eventId, List<Long> seatIds) {
}
