package io.github.mikpaszkowski.flashsale.reservation.seats;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mikpaszkowski.flashsale.reservation.IntegrationTest;
import io.github.mikpaszkowski.flashsale.reservation.ReservationProperties;
import io.github.mikpaszkowski.flashsale.reservation.ReservationProperties.Locking;
import io.github.mikpaszkowski.flashsale.reservation.outbox.Outbox;
import io.github.mikpaszkowski.flashsale.reservation.reservations.Reservation;
import io.github.mikpaszkowski.flashsale.reservation.reservations.ReservationService;
import io.github.mikpaszkowski.flashsale.reservation.reservations.ReservationStore;
import io.github.mikpaszkowski.flashsale.reservation.reservations.SeatRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

/** Dużo klientów naraz walczy o te same miejsca. Wynik ma być poprawny przy każdej strategii blokowania. */
class SeatContentionTest extends IntegrationTest {

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private SeatStore seats;

    @Autowired
    private ReservationStore reservations;

    @Autowired
    private Outbox outbox;

    @Autowired
    private ReservationProperties properties;

    @ParameterizedTest
    @EnumSource(LockingStrategy.class)
    void neverGivesOneSeatToTwoReservations(LockingStrategy strategy) throws Exception {
        List<Reservation> reserved = race(strategy, 50, new SeatRequest.BestAvailable(1, "S01", 2));

        List<Long> seatIds = reserved.stream().flatMap(r -> r.seats().stream()).map(Seat::id).toList();
        assertThat(seatIds).doesNotHaveDuplicates().hasSizeLessThanOrEqualTo(SEATS);
        assertThat(count("SELECT count(*) FROM seat WHERE status = 'HELD'")).isEqualTo(seatIds.size());
        assertThat(count("SELECT count(*) FROM reservation")).isEqualTo(reserved.size());
        assertThat(reserved).isNotEmpty();
    }

    @ParameterizedTest
    @EnumSource(LockingStrategy.class)
    void onlyOneClientGetsTheSameSeat(LockingStrategy strategy) throws Exception {
        List<Reservation> reserved = race(strategy, 20, new SeatRequest.Chosen(1, List.of(seat(7))));

        assertThat(reserved).hasSize(1);
    }

    /** Puszcza wszystkich klientów jednocześnie i zwraca udane rezerwacje. Jedyny dozwolony błąd to 409. */
    private List<Reservation> race(LockingStrategy strategy, int clients, SeatRequest request) throws Exception {
        ReservationService service = new ReservationService(transactionManager, seats, reservations, outbox,
                new ReservationProperties(
                        properties.holdDuration(), new Locking(strategy, 10), properties.outbox(), properties.expiry()));
        CountDownLatch start = new CountDownLatch(1);
        List<Reservation> reserved = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(clients)) {
            List<Future<Reservation>> results = new ArrayList<>();
            for (int i = 0; i < clients; i++) {
                String client = "client-" + i;
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        return service.reserve(client, request);
                    } catch (ResponseStatusException e) {
                        assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                        return null;
                    }
                }));
            }
            start.countDown();
            for (Future<Reservation> result : results) {
                Reservation reservation = result.get();
                if (reservation != null) {
                    reserved.add(reservation);
                }
            }
        }
        return reserved;
    }
}
