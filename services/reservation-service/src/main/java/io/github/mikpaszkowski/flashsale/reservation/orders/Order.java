package io.github.mikpaszkowski.flashsale.reservation.orders;

import java.util.List;
import java.util.UUID;

/** Kwota w groszach. */
public record Order(
        UUID id,
        UUID reservationId,
        long eventId,
        String clientId,
        OrderStatus status,
        long amount,
        String currency,
        List<Long> seatIds) {
}
