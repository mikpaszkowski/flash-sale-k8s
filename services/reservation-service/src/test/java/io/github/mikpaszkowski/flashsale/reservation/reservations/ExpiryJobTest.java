package io.github.mikpaszkowski.flashsale.reservation.reservations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.mikpaszkowski.flashsale.events.Topics;
import io.github.mikpaszkowski.flashsale.reservation.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ExpiryJobTest extends IntegrationTest {

    @Autowired
    private ExpiryJob job;

    @Test
    void returnsSeatsOfExpiredReservation() throws Exception {
        UUID expired = reserveSeats(1, 2);
        UUID active = reserveSeats(3);
        expire(expired);

        job.releaseExpired();

        assertThat(reservationStatus(expired)).isEqualTo("EXPIRED");
        assertThat(seatStatus(1)).isEqualTo("AVAILABLE");
        assertThat(seatStatus(2)).isEqualTo("AVAILABLE");
        assertThat(reservationStatus(active)).isEqualTo("HELD");
        assertThat(seatStatus(3)).isEqualTo("HELD");
        String change = outbox(Topics.INVENTORY_CHANGED).getLast();
        assertThat(JsonPath.<List<String>>read(change, "$.seats[*].status")).containsExactly("AVAILABLE", "AVAILABLE");

        checkout(expired).andExpect(status().isConflict());
        reserveSeats(1);
    }

    @Test
    void neverTakesSeatsFromAuthorizedOrder() throws Exception {
        UUID reservation = reserveSeats(1);
        checkout(reservation).andExpect(status().isAccepted());
        expire(reservation);

        job.releaseExpired();

        assertThat(reservationStatus(reservation)).isEqualTo("CHECKED_OUT");
        assertThat(seatStatus(1)).isEqualTo("HELD");
    }

    /** Domyślnie zadanie działa w każdej replice, więc dwa na raz to zwykła sytuacja. */
    @Test
    void jobsRunningTogetherReleaseEachSeatOnce() throws Exception {
        for (int number = 1; number <= 20; number++) {
            expire(reserveSeats(number));
        }

        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Future<?>> runs = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                runs.add(pool.submit(() -> {
                    start.await();
                    job.releaseExpired();
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> run : runs) {
                run.get();
            }
        }

        assertThat(count("SELECT count(*) FROM seat WHERE status = 'AVAILABLE'")).isEqualTo(SEATS);
        assertThat(count("SELECT max(version) FROM seat")).isEqualTo(2);
        assertThat(outbox(Topics.INVENTORY_CHANGED)).hasSize(40);
    }

    private void expire(UUID reservation) {
        jdbc.sql("UPDATE reservation SET expires_at = now() - interval '1 second' WHERE id = ?")
                .param(reservation).update();
    }
}
