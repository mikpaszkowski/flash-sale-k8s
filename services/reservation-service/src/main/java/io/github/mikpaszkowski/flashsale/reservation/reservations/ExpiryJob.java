package io.github.mikpaszkowski.flashsale.reservation.reservations;

import io.github.mikpaszkowski.flashsale.events.InventoryChanged;
import io.github.mikpaszkowski.flashsale.events.SeatChange;
import io.github.mikpaszkowski.flashsale.events.Topics;
import io.github.mikpaszkowski.flashsale.reservation.ReservationProperties;
import io.github.mikpaszkowski.flashsale.reservation.outbox.Outbox;
import io.github.mikpaszkowski.flashsale.reservation.reservations.ReservationStore.Expired;
import io.github.mikpaszkowski.flashsale.reservation.seats.SeatStore;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Zwraca do sprzedaży miejsca z rezerwacji, których nikt nie opłacił na czas. Działa w każdej replice: wynik jest
 * poprawny, ale repliki czekają na siebie nawzajem i powtarzają tę samą pracę.
 */
@Component
@Profile("!seed")
public class ExpiryJob {

    private final TransactionTemplate transaction;
    private final ReservationStore reservations;
    private final SeatStore seats;
    private final Outbox outbox;
    private final int batchSize;

    public ExpiryJob(
            PlatformTransactionManager transactionManager,
            ReservationStore reservations,
            SeatStore seats,
            Outbox outbox,
            ReservationProperties properties) {
        this.transaction = new TransactionTemplate(transactionManager);
        this.reservations = reservations;
        this.seats = seats;
        this.outbox = outbox;
        this.batchSize = properties.expiry().batchSize();
    }

    @Scheduled(fixedDelayString = "${reservation.expiry.interval}")
    void releaseExpired() {
        int released;
        do {
            released = transaction.execute(status -> releaseBatch());
        } while (released == batchSize);
    }

    private int releaseBatch() {
        List<Expired> expired = reservations.lockExpired(batchSize);
        for (Expired reservation : expired) {
            List<SeatChange> changes = seats.release(reservation.id());
            reservations.markExpired(reservation.id());
            UUID messageId = UUID.randomUUID();
            outbox.add(Topics.INVENTORY_CHANGED, reservation.eventId(), messageId,
                    new InventoryChanged(messageId, Instant.now(), reservation.eventId(), changes));
        }
        return expired.size();
    }
}
