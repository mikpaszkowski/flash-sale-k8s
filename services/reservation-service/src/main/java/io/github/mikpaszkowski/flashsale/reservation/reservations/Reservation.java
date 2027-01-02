package io.github.mikpaszkowski.flashsale.reservation.reservations;

import io.github.mikpaszkowski.flashsale.reservation.seats.Seat;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record Reservation(
        UUID id,
        long eventId,
        String clientId,
        ReservationStatus status,
        List<Seat> seats,
        long totalAmount,
        Instant expiresAt) {
}
