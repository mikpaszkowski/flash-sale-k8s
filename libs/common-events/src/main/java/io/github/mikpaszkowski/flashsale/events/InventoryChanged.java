package io.github.mikpaszkowski.flashsale.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Zmienił się stan miejsc. */
public record InventoryChanged(UUID messageId, Instant occurredAt, long eventId, List<SeatChange> seats) {
}
