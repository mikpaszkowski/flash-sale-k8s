package io.github.mikpaszkowski.flashsale.reservation.payments;

/** Wynik autoryzacji karty. */
public sealed interface PaymentResult {

    record Approved(String authorizationId) implements PaymentResult {
    }

    /** Bank odmówił. Inna karta może zadziałać. */
    record Declined() implements PaymentResult {
    }

    /** Nie wiadomo, czy autoryzacja się udała. Ponowienie z tym samym kluczem jest bezpieczne. */
    record Failed(boolean timeout) implements PaymentResult {
    }
}
