package io.github.mikpaszkowski.flashsale.events;

/** {@code version} rośnie przy każdej zmianie miejsca, więc odbiorca może pominąć zmianę starszą niż ta, którą zna. */
public record SeatChange(long seatId, String sectionId, SeatStatus status, long version) {
}
