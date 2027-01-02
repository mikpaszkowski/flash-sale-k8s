package io.github.mikpaszkowski.flashsale.reservation.orders;

import io.github.mikpaszkowski.flashsale.events.OrderAuthorized;
import io.github.mikpaszkowski.flashsale.events.Topics;
import io.github.mikpaszkowski.flashsale.reservation.outbox.Outbox;
import io.github.mikpaszkowski.flashsale.reservation.payments.PaymentClient;
import io.github.mikpaszkowski.flashsale.reservation.payments.PaymentResult;
import io.github.mikpaszkowski.flashsale.reservation.reservations.Reservation;
import io.github.mikpaszkowski.flashsale.reservation.reservations.ReservationStore;
import io.github.mikpaszkowski.flashsale.reservation.seats.Seat;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CheckoutService {

    private static final String CURRENCY = "PLN";

    private final TransactionTemplate transaction;
    private final ReservationStore reservations;
    private final OrderStore orders;
    private final PaymentClient payments;
    private final Outbox outbox;

    public CheckoutService(
            PlatformTransactionManager transactionManager,
            ReservationStore reservations,
            OrderStore orders,
            PaymentClient payments,
            Outbox outbox) {
        this.transaction = new TransactionTemplate(transactionManager);
        this.reservations = reservations;
        this.orders = orders;
        this.payments = payments;
        this.outbox = outbox;
    }

    /**
     * Autoryzacja karty odbywa się poza transakcją, żeby wolny operator nie trzymał połączenia z bazą. Przez ten czas
     * rezerwacja może wygasnąć, dlatego po autoryzacji jej stan jest sprawdzany drugi raz, już pod blokadą.
     */
    public UUID checkout(UUID reservationId, String cardToken) {
        Reservation reservation = reservations.find(reservationId).orElseThrow(CheckoutService::notFound);
        Optional<UUID> existing = existingOrder(reservation);
        if (existing.isPresent()) {
            return existing.get();
        }
        return switch (payments.authorize(reservationId, reservation.totalAmount(), CURRENCY, cardToken)) {
            case PaymentResult.Approved approved ->
                    transaction.execute(status -> createOrder(reservationId, approved.authorizationId()));
            case PaymentResult.Declined() ->
                    throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "Karta odrzucona");
            case PaymentResult.Failed(boolean timeout) -> throw new ResponseStatusException(
                    timeout ? HttpStatus.GATEWAY_TIMEOUT : HttpStatus.SERVICE_UNAVAILABLE,
                    "Płatność chwilowo niedostępna, rezerwacja nadal trwa");
        };
    }

    private UUID createOrder(UUID reservationId, String authorizationId) {
        Reservation reservation = reservations.lock(reservationId).orElseThrow(CheckoutService::notFound);
        Optional<UUID> existing = existingOrder(reservation);
        if (existing.isPresent()) {
            return existing.get();
        }
        UUID orderId = UUID.randomUUID();
        orders.insert(orderId, reservation, CURRENCY, authorizationId);
        reservations.markCheckedOut(reservationId);

        UUID messageId = UUID.randomUUID();
        outbox.add(Topics.ORDERS_AUTHORIZED, reservation.eventId(), messageId, new OrderAuthorized(
                messageId,
                Instant.now(),
                orderId,
                reservation.eventId(),
                reservation.clientId(),
                reservation.seats().stream().map(Seat::id).toList(),
                reservation.totalAmount(),
                CURRENCY,
                authorizationId));
        return orderId;
    }

    /** Ponowiony checkout dostaje to samo zamówienie. Wygasła rezerwacja kończy się błędem 409. */
    private Optional<UUID> existingOrder(Reservation reservation) {
        return switch (reservation.status()) {
            case HELD -> Optional.empty();
            case CHECKED_OUT -> orders.findByReservation(reservation.id()).map(Order::id);
            // Autoryzacja bez obciążenia wygasa sama, więc klient nie traci pieniędzy.
            case EXPIRED -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Rezerwacja wygasła");
        };
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Nie ma takiej rezerwacji");
    }
}
