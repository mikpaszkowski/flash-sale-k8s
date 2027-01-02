package io.github.mikpaszkowski.flashsale.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Karta została obciążona, można wystawić bilety. Kwota w groszach. */
public record PaymentCompleted(
        UUID messageId,
        Instant occurredAt,
        UUID orderId,
        long eventId,
        String clientId,
        List<Long> seatIds,
        long amount,
        String currency,
        String captureId) {
}
