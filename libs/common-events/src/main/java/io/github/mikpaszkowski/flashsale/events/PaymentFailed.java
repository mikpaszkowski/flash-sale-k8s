package io.github.mikpaszkowski.flashsale.events;

import java.time.Instant;
import java.util.UUID;

/** Obciążenie karty ostatecznie się nie udało, miejsca wracają do sprzedaży. */
public record PaymentFailed(UUID messageId, Instant occurredAt, UUID orderId, long eventId, String reason) {
}
