package io.github.mikpaszkowski.flashsale.events;

import java.util.List;

/**
 * Dane startowe wspólne dla usług i scenariuszy obciążenia. Każda usługa ma własną bazę, więc identyfikatory są
 * wyliczane tak samo w każdej z nich, zamiast być skądś pobierane.
 */
public final class SeedEvents {

    /** Wydarzenie 1 jest „gorące”: to o jego miejsca walczy ruch w scenariuszu flash-sale. */
    public static final List<SeedEvent> ALL = List.of(
            new SeedEvent(1, "Finał na stadionie", 50, 1000, 24_900),
            new SeedEvent(2, "Koncert symfoniczny", 10, 200, 12_900),
            new SeedEvent(3, "Festiwal jazzowy", 10, 200, 9_900),
            new SeedEvent(4, "Wieczór stand-upu", 10, 200, 7_900),
            new SeedEvent(5, "Spektakl teatralny", 10, 200, 8_900));

    private SeedEvents() {
    }
}
