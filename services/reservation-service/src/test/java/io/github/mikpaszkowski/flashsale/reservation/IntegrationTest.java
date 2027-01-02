package io.github.mikpaszkowski.flashsale.reservation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Wspólna baza testów: cała usługa z prawdziwym Postgresem i 40 miejscami w sektorze S01 wydarzenia 1. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(Containers.class)
public abstract class IntegrationTest {

    protected static final int SEATS = 40;
    protected static final long PRICE = 12_000;

    protected static final PaymentStub payments = new PaymentStub();

    @DynamicPropertySource
    static void paymentAddress(DynamicPropertyRegistry registry) {
        registry.add("payment.base-url", payments::uri);
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcClient jdbc;

    @BeforeEach
    void resetDatabase() {
        payments.reset();
        jdbc.sql("TRUNCATE seat, reservation, orders, order_seat, outbox, processed_message").update();
        jdbc.sql("""
                INSERT INTO seat (id, event_id, section_id, number, price)
                SELECT 1000000 + n, 1, 'S01', n, :price FROM generate_series(1, :seats) n
                """).param("price", PRICE).param("seats", SEATS).update();
    }

    protected static long seat(int number) {
        return 1_000_000L + number;
    }

    /** Rezerwuje miejsca przez API i zwraca id rezerwacji. */
    protected UUID reserveSeats(int... numbers) throws Exception {
        String ids = Arrays.stream(numbers).mapToObj(n -> Long.toString(seat(n))).collect(Collectors.joining(","));
        String json = mvc.perform(post("/api/reservations")
                        .header("X-Client-Id", "client-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":1,\"seatIds\":[" + ids + "]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.id"));
    }

    protected ResultActions checkout(UUID reservationId) throws Exception {
        return mvc.perform(post("/api/reservations/{id}/checkout", reservationId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"cardToken\":\"tok_ok\"}"));
    }

    protected UUID orderId(ResultActions checkout) throws Exception {
        String json = checkout.andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.orderId"));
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
