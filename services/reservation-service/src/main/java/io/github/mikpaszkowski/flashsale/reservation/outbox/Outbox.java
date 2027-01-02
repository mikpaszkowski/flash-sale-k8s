package io.github.mikpaszkowski.flashsale.reservation.outbox;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Zdarzenia do wysłania. Zapis w tej samej transakcji co zmiana danych sprawia, że albo zapisze się jedno i drugie,
 * albo nic. Do Kafki wysyła je osobne zadanie.
 */
@Component
public class Outbox {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public Outbox(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String topic, long partitionKey, UUID messageId, Object event) {
        jdbc.sql("""
                        INSERT INTO outbox (message_id, topic, partition_key, payload)
                        VALUES (:messageId, :topic, :partitionKey, :payload)
                        """)
                .param("messageId", messageId)
                .param("topic", topic)
                .param("partitionKey", Long.toString(partitionKey))
                .param("payload", json.writeValueAsString(event))
                .update();
    }
}
