package io.github.mikpaszkowski.flashsale.events;

/** Wydarzenie z danych startowych. Cena jednego miejsca w groszach. */
public record SeedEvent(long id, String name, int sections, int seatsPerSection, long price) {

    private static final long SEAT_IDS_PER_EVENT = 1_000_000;

    /** Numery sektorów i miejsc zaczynają się od 1. */
    public long seatId(int section, int number) {
        return id * SEAT_IDS_PER_EVENT + (long) (section - 1) * seatsPerSection + number;
    }

    public String sectionId(int section) {
        return "S%02d".formatted(section);
    }
}
