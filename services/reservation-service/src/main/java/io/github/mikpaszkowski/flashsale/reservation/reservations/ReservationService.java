package io.github.mikpaszkowski.flashsale.reservation.reservations;

import io.github.mikpaszkowski.flashsale.events.InventoryChanged;
import io.github.mikpaszkowski.flashsale.events.SeatChange;
import io.github.mikpaszkowski.flashsale.events.SeatStatus;
import io.github.mikpaszkowski.flashsale.events.Topics;
import io.github.mikpaszkowski.flashsale.reservation.ReservationProperties;
import io.github.mikpaszkowski.flashsale.reservation.outbox.Outbox;
import io.github.mikpaszkowski.flashsale.reservation.seats.LockingStrategy;
import io.github.mikpaszkowski.flashsale.reservation.seats.Seat;
import io.github.mikpaszkowski.flashsale.reservation.seats.SeatConflictException;
import io.github.mikpaszkowski.flashsale.reservation.seats.SeatStore;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReservationService {

    private final TransactionTemplate transaction;
    private final SeatStore seats;
    private final ReservationStore reservations;
    private final Outbox outbox;
    private final ReservationProperties properties;

    public ReservationService(
            PlatformTransactionManager transactionManager,
            SeatStore seats,
            ReservationStore reservations,
            Outbox outbox,
            ReservationProperties properties) {
        this.transaction = new TransactionTemplate(transactionManager);
        this.seats = seats;
        this.reservations = reservations;
        this.outbox = outbox;
        this.properties = properties;
    }

    /** Każda próba to osobna transakcja. Ponowienie następuje od razu, bez przerwy. */
    public Reservation reserve(String clientId, SeatRequest request) {
        for (int attempt = 1; attempt <= properties.locking().maxAttempts(); attempt++) {
            try {
                return transaction.execute(status -> tryReserve(clientId, request));
            } catch (SeatConflictException | PessimisticLockingFailureException e) {
                // Ktoś inny był szybszy. Następna próba zobaczy już aktualny stan miejsc.
            }
        }
        throw conflict("Zbyt wielu chętnych na te same miejsca, spróbuj ponownie");
    }

    private Reservation tryReserve(String clientId, SeatRequest request) {
        List<Seat> chosen = switch (request) {
            case SeatRequest.Chosen chosenSeats -> choose(chosenSeats);
            case SeatRequest.BestAvailable bestAvailable -> choose(bestAvailable);
        };
        UUID id = UUID.randomUUID();
        List<SeatChange> changes = seats.hold(chosen, id);
        Reservation reservation =
                reservations.insert(id, request.eventId(), clientId, chosen, properties.holdDuration());

        UUID messageId = UUID.randomUUID();
        outbox.add(Topics.INVENTORY_CHANGED, request.eventId(), messageId,
                new InventoryChanged(messageId, Instant.now(), request.eventId(), changes));
        return reservation;
    }

    private List<Seat> choose(SeatRequest.Chosen request) {
        List<Long> ids = request.seatIds();
        if (seats.countExisting(request.eventId(), ids) < ids.size()) {
            throw notFound("Nie ma takich miejsc na tym wydarzeniu");
        }
        // Przy skip-locked brakuje tu miejsc, które ktoś właśnie zajmuje.
        List<Seat> locked = seats.lock(ids, strategy());
        if (locked.size() < ids.size() || locked.stream().anyMatch(seat -> seat.status() != SeatStatus.AVAILABLE)) {
            throw conflict("Wybrane miejsca są już zajęte");
        }
        return locked;
    }

    private List<Seat> choose(SeatRequest.BestAvailable request) {
        List<Seat> locked =
                seats.lockAvailable(request.eventId(), request.sectionId(), request.quantity(), strategy());
        if (locked.size() == request.quantity()) {
            return locked;
        }
        int available = seats.countAvailable(request.eventId(), request.sectionId());
        if (available >= request.quantity()) {
            // Wolne miejsca są, tylko inne niż te, na które trafiło zapytanie.
            throw new SeatConflictException();
        }
        if (available == 0 && !seats.sectionExists(request.eventId(), request.sectionId())) {
            throw notFound("Nie ma takiego sektora na tym wydarzeniu");
        }
        throw conflict("W sektorze nie ma już tylu wolnych miejsc");
    }

    private LockingStrategy strategy() {
        return properties.locking().strategy();
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }

    private static ResponseStatusException notFound(String reason) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, reason);
    }
}
