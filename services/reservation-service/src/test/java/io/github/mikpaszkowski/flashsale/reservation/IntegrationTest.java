package io.github.mikpaszkowski.flashsale.reservation;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/** Wspólna baza testów: cała usługa z prawdziwym Postgresem i 40 miejscami w sektorze S01 wydarzenia 1. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(Containers.class)
public abstract class IntegrationTest {

    protected static final int SEATS = 40;
    protected static final long PRICE = 12_000;

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcClient jdbc;

    @BeforeEach
    void resetDatabase() {
        jdbc.sql("TRUNCATE seat, reservation, orders, order_seat, outbox, processed_message").update();
        jdbc.sql("""
                INSERT INTO seat (id, event_id, section_id, number, price)
                SELECT 1000000 + n, 1, 'S01', n, :price FROM generate_series(1, :seats) n
                """).param("price", PRICE).param("seats", SEATS).update();
    }

    protected static long seat(int number) {
        return 1_000_000L + number;
    }

    protected String seatStatus(int number) {
        return jdbc.sql("SELECT status FROM seat WHERE id = ?").param(seat(number)).query(String.class).single();
    }

    protected long count(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(Long.class).single();
    }

    protected List<String> outbox(String topic) {
        return jdbc.sql("SELECT payload FROM outbox WHERE topic = ? ORDER BY id").param(topic).query(String.class).list();
    }

    protected String reservationStatus(UUID id) {
        return jdbc.sql("SELECT status FROM reservation WHERE id = ?").param(id).query(String.class).single();
    }
}
