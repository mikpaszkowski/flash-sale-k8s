package io.github.mikpaszkowski.flashsale.reservation.seats;

import io.github.mikpaszkowski.flashsale.events.SeatStatus;

public record Seat(long id, long eventId, String sectionId, int number, long price, SeatStatus status, long version) {
}
