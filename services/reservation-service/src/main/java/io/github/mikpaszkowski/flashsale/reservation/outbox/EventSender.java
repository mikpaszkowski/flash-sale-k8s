package io.github.mikpaszkowski.flashsale.reservation.outbox;

/** Wysyła jedno zdarzenie i wraca dopiero, gdy broker je potwierdzi. Brak potwierdzenia to wyjątek. */
@FunctionalInterface
public interface EventSender {

    void send(String topic, String key, String payload);
}
