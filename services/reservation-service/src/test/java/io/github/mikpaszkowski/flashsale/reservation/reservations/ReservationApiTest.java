package io.github.mikpaszkowski.flashsale.reservation.reservations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.mikpaszkowski.flashsale.events.Topics;
import io.github.mikpaszkowski.flashsale.reservation.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class ReservationApiTest extends IntegrationTest {

    @Test
    void reservesChosenSeats() throws Exception {
        String json = reserve("""
                {"eventId":1,"seatIds":[1000002,1000001]}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("HELD"))
                .andExpect(jsonPath("$.eventId").value(1))
                .andExpect(jsonPath("$.totalAmount").value(24_000))
                .andExpect(jsonPath("$.seats", hasSize(2)))
                .andExpect(jsonPath("$.seats[0].id").value(1_000_001))
                .andExpect(jsonPath("$.seats[0].sectionId").value("S01"))
                .andExpect(jsonPath("$.seats[0].number").value(1))
                .andExpect(jsonPath("$.seats[0].price").value(12_000))
                .andReturn().getResponse().getContentAsString();

        Instant expiresAt = Instant.parse(JsonPath.read(json, "$.expiresAt"));
        assertThat(Duration.between(Instant.now(), expiresAt)).isBetween(Duration.ofMinutes(9), Duration.ofMinutes(11));
        assertThat(seatStatus(1)).isEqualTo("HELD");
        assertThat(seatStatus(3)).isEqualTo("AVAILABLE");
    }

    @Test
    void reservesBestAvailableSeats() throws Exception {
        reserve("""
                {"eventId":1,"seatIds":[1000001]}""").andExpect(status().isCreated());

        reserve("""
                {"eventId":1,"sectionId":"S01","quantity":2}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seats[0].number").value(2))
                .andExpect(jsonPath("$.seats[1].number").value(3));
    }

    @Test
    void publishesInventoryChangeTogetherWithReservation() throws Exception {
        reserve("""
                {"eventId":1,"seatIds":[1000005]}""").andExpect(status().isCreated());

        List<String> messages = outbox(Topics.INVENTORY_CHANGED);
        assertThat(messages).hasSize(1);
        assertThat(JsonPath.<Integer>read(messages.getFirst(), "$.eventId")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(messages.getFirst(), "$.seats[0].seatId")).isEqualTo(1_000_005);
        assertThat(JsonPath.<String>read(messages.getFirst(), "$.seats[0].status")).isEqualTo("HELD");
        assertThat(JsonPath.<Integer>read(messages.getFirst(), "$.seats[0].version")).isEqualTo(1);
    }

    @Test
    void refusesTakenSeatAndReservesNothing() throws Exception {
        reserve("""
                {"eventId":1,"seatIds":[1000002]}""").andExpect(status().isCreated());

        reserve("""
                {"eventId":1,"seatIds":[1000001,1000002]}""").andExpect(status().isConflict());

        assertThat(seatStatus(1)).isEqualTo("AVAILABLE");
        assertThat(count("SELECT count(*) FROM reservation")).isEqualTo(1);
        assertThat(outbox(Topics.INVENTORY_CHANGED)).hasSize(1);
    }

    @Test
    void refusesWhenSectionHasTooFewSeats() throws Exception {
        for (int i = 0; i < 4; i++) {
            reserve("""
                    {"eventId":1,"sectionId":"S01","quantity":9}""").andExpect(status().isCreated());
        }

        reserve("""
                {"eventId":1,"sectionId":"S01","quantity":5}""").andExpect(status().isConflict());
        reserve("""
                {"eventId":1,"sectionId":"S01","quantity":4}""").andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            {"eventId":9,"seatIds":[1000001]}""",
            """
            {"eventId":1,"seatIds":[1000001,1999999]}""",
            """
            {"eventId":1,"sectionId":"S99","quantity":1}"""
    })
    void unknownSeatsGiveNotFound(String body) throws Exception {
        reserve(body).andExpect(status().isNotFound());

        assertThat(seatStatus(1)).isEqualTo("AVAILABLE");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            {"seatIds":[1000001]}""",
            """
            {"eventId":1}""",
            """
            {"eventId":1,"seatIds":[]}""",
            """
            {"eventId":1,"seatIds":[1000001,1000001]}""",
            """
            {"eventId":1,"seatIds":[1,2,3,4,5,6,7,8,9,10,11]}""",
            """
            {"eventId":1,"seatIds":[1000001,null]}""",
            """
            {"eventId":1,"seatIds":[1000001],"sectionId":"S01","quantity":1}""",
            """
            {"eventId":1,"sectionId":"S01"}""",
            """
            {"eventId":1,"sectionId":"S01","quantity":0}""",
            """
            {"eventId":1,"sectionId":"S01","quantity":11}"""
    })
    void rejectsInvalidRequest(String body) throws Exception {
        reserve(body).andExpect(status().isBadRequest());
    }

    @Test
    void requiresValidClientId() throws Exception {
        String body = """
                {"eventId":1,"seatIds":[1000001]}""";

        mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/reservations").header("X-Client-Id", " ")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/reservations").header("X-Client-Id", "x".repeat(129))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsReservationById() throws Exception {
        String json = reserve("""
                {"eventId":1,"seatIds":[1000001]}""").andReturn().getResponse().getContentAsString();

        mvc.perform(get("/api/reservations/{id}", JsonPath.<String>read(json, "$.id")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HELD"))
                .andExpect(jsonPath("$.seats[0].id").value(1_000_001));
        mvc.perform(get("/api/reservations/{id}", "00000000-0000-0000-0000-000000000000"))
                .andExpect(status().isNotFound());
    }

    private ResultActions reserve(String body) throws Exception {
        return mvc.perform(post("/api/reservations")
                .header("X-Client-Id", "client-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
