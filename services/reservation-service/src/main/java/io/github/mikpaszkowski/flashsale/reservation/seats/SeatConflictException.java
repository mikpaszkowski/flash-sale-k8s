package io.github.mikpaszkowski.flashsale.reservation.seats;

/** Ktoś inny zmienił te same miejsca w tej samej chwili. To normalna sytuacja, więc wyjątek nie zbiera stosu. */
public class SeatConflictException extends RuntimeException {

    public SeatConflictException() {
        super("Miejsca zmieniły się po odczycie", null, false, false);
    }
}
