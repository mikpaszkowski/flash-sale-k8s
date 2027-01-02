package io.github.mikpaszkowski.flashsale.reservation.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mikpaszkowski.flashsale.reservation.IntegrationTest;
import io.github.mikpaszkowski.flashsale.reservation.ReservationProperties;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Awaria Kafki. Wiersze są w niezatwierdzonej transakcji, więc nie zabierze ich działająca w tle usługa. */
class OutboxPublisherTest extends IntegrationTest {

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ReservationProperties properties;

    @Autowired
    private Outbox outbox;

    private final List<String> sent = new ArrayList<>();

    @Test
    void keepsEventsWhileKafkaIsDownAndSendsThemLaterInOrder() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            addEvents(3);

            publisher((topic, key, payload) -> {
                throw new IllegalStateException("brak połączenia");
            }).publishBatch();
            assertThat(unpublished()).isEqualTo(3);

            publisher((topic, key, payload) -> sent.add(topic + " " + key + " " + payload)).publishBatch();
            assertThat(unpublished()).isZero();
            assertThat(sent).containsExactly("t 1 0", "t 1 1", "t 1 2");
            status.setRollbackOnly();
        });
    }

    @Test
    void failureInTheMiddleDoesNotRepeatWhatWasAlreadySent() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            addEvents(3);

            publisher((topic, key, payload) -> {
                if (payload.equals("1")) {
                    throw new IllegalStateException("brak połączenia");
                }
                sent.add(payload);
            }).publishBatch();

            assertThat(sent).containsExactly("0");
            assertThat(unpublished()).isEqualTo(2);
            status.setRollbackOnly();
        });
    }

    private void addEvents(int count) {
        for (int i = 0; i < count; i++) {
            outbox.add("t", 1, UUID.randomUUID(), i);
        }
    }

    private OutboxPublisher publisher(EventSender sender) {
        return new OutboxPublisher(transactionManager, jdbc, sender, properties);
    }

    private long unpublished() {
        return count("SELECT count(*) FROM outbox WHERE published_at IS NULL");
    }
}
