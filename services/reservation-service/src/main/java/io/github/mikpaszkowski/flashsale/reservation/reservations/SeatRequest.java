package io.github.mikpaszkowski.flashsale.reservation.reservations;

import java.util.List;

/** O jakie miejsca prosi klient. */
public sealed interface SeatRequest {

    long eventId();

    /** Konkretne miejsca. */
    record Chosen(long eventId, List<Long> seatIds) implements SeatRequest {
    }

    /** Dowolne wolne miejsca w sektorze. */
    record BestAvailable(long eventId, String sectionId, int quantity) implements SeatRequest {
    }
}
