package io.github.mikpaszkowski.flashsale.reservation.seats;

/** Jak zablokować wybrane miejsca, zanim zostaną zajęte. */
public enum LockingStrategy {

    /** Bez blokady. Konflikt wychodzi na jaw dopiero przy zapisie i kończy się ponowieniem. */
    OPTIMISTIC(""),

    /** Czeka, aż inne transakcje zwolnią te same wiersze. */
    PESSIMISTIC("FOR UPDATE"),

    /** Pomija wiersze zablokowane przez innych i bierze następne wolne. */
    SKIP_LOCKED("FOR UPDATE SKIP LOCKED");

    private final String sql;

    LockingStrategy(String sql) {
        this.sql = sql;
    }

    String sql() {
        return sql;
    }
}
