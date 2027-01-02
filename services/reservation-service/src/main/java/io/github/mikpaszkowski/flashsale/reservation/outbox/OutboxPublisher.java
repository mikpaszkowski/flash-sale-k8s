package io.github.mikpaszkowski.flashsale.reservation.outbox;

import io.github.mikpaszkowski.flashsale.reservation.ReservationProperties;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Przenosi zdarzenia z outboxa do Kafki. Gdy proces padnie między wysłaniem a oznaczeniem wiersza, zdarzenie pójdzie
 * drugi raz, dlatego odbiorcy muszą pomijać powtórki.
 */
@Component
@Profile("!seed")
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final TransactionTemplate transaction;
    private final JdbcClient jdbc;
    private final EventSender sender;
    private final int batchSize;

    public OutboxPublisher(
            PlatformTransactionManager transactionManager,
            JdbcClient jdbc,
            EventSender sender,
            ReservationProperties properties) {
        this.transaction = new TransactionTemplate(transactionManager);
        this.jdbc = jdbc;
        this.sender = sender;
        this.batchSize = properties.outbox().batchSize();
    }

    @Scheduled(fixedDelayString = "${reservation.outbox.interval}")
    void publishAll() {
        int published;
        do {
            published = publishBatch();
        } while (published == batchSize);
    }

    /** Wiersze zabrane przez inną replikę są pomijane, więc repliki dzielą się pracą. */
    int publishBatch() {
        return transaction.execute(status -> {
            List<OutboxRow> rows = jdbc.sql("""
                            SELECT id, topic, partition_key, payload FROM outbox
                            WHERE published_at IS NULL ORDER BY id LIMIT :limit FOR UPDATE SKIP LOCKED
                            """)
                    .param("limit", batchSize)
                    .query(OutboxRow.class)
                    .list();
            List<Long> sent = new ArrayList<>();
            try {
                for (OutboxRow row : rows) {
                    sender.send(row.topic(), row.partitionKey(), row.payload());
                    sent.add(row.id());
                }
            } catch (RuntimeException e) {
                log.warn("Nie udało się wysłać zdarzenia do Kafki, spróbuję ponownie: {}", e.toString());
            }
            if (!sent.isEmpty()) {
                jdbc.sql("UPDATE outbox SET published_at = now() WHERE id IN (:ids)").param("ids", sent).update();
            }
            return sent.size();
        });
    }

    record OutboxRow(long id, String topic, String partitionKey, String payload) {
    }
}
