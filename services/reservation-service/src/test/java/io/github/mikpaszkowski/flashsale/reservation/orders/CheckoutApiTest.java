package io.github.mikpaszkowski.flashsale.reservation.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.mikpaszkowski.flashsale.events.Topics;
import io.github.mikpaszkowski.flashsale.reservation.IntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;

class CheckoutApiTest extends IntegrationTest {

    @Test
    void createsAuthorizedOrder() throws Exception {
        UUID reservation = reserveSeats(1, 2);

        UUID order = orderId(checkout(reservation));

        mvc.perform(get("/api/orders/{id}", order))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(order.toString()))
                .andExpect(jsonPath("$.reservationId").value(reservation.toString()))
                .andExpect(jsonPath("$.eventId").value(1))
                .andExpect(jsonPath("$.status").value("AUTHORIZED"))
                .andExpect(jsonPath("$.amount").value(24_000))
                .andExpect(jsonPath("$.currency").value("PLN"))
                .andExpect(jsonPath("$.seatIds", contains(1_000_001, 1_000_002)));
        assertThat(reservationStatus(reservation)).isEqualTo("CHECKED_OUT");
    }

    @Test
    void authorizesWithReservationIdAsIdempotencyKey() throws Exception {
        UUID reservation = reserveSeats(1, 2);

        checkout(reservation).andExpect(status().isAccepted());

        assertThat(payments.requests()).hasSize(1);
        var request = payments.requests().getFirst();
        assertThat(request.idempotencyKey()).isEqualTo(reservation.toString());
        assertThat(JsonPath.<Integer>read(request.body(), "$.amount")).isEqualTo(24_000);
        assertThat(JsonPath.<String>read(request.body(), "$.currency")).isEqualTo("PLN");
        assertThat(JsonPath.<String>read(request.body(), "$.cardToken")).isEqualTo("tok_ok");
    }

    @Test
    void publishesAuthorizedOrderTogetherWithIt() throws Exception {
        UUID order = orderId(checkout(reserveSeats(3)));

        List<String> messages = outbox(Topics.ORDERS_AUTHORIZED);
        assertThat(messages).hasSize(1);
        String message = messages.getFirst();
        assertThat(JsonPath.<String>read(message, "$.orderId")).isEqualTo(order.toString());
        assertThat(JsonPath.<String>read(message, "$.clientId")).isEqualTo("client-1");
        assertThat(JsonPath.<String>read(message, "$.authorizationId")).isEqualTo("auth_1");
        assertThat(JsonPath.<List<Integer>>read(message, "$.seatIds")).containsExactly(1_000_003);
    }

    @Test
    void declinedCardKeepsReservation() throws Exception {
        UUID reservation = reserveSeats(1);
        payments.decline();

        checkout(reservation).andExpect(status().isPaymentRequired());
        assertThat(reservationStatus(reservation)).isEqualTo("HELD");
        assertThat(count("SELECT count(*) FROM orders")).isZero();

        payments.approve();
        checkout(reservation).andExpect(status().isAccepted());
    }

    @ParameterizedTest
    @CsvSource({"500,503", "503,503", "504,504", "400,503"})
    void paymentFailureKeepsReservation(int paymentStatus, int expected) throws Exception {
        UUID reservation = reserveSeats(1);
        payments.respond(paymentStatus, "{}");

        checkout(reservation).andExpect(status().is(expected));
        assertThat(reservationStatus(reservation)).isEqualTo("HELD");

        payments.approve();
        checkout(reservation).andExpect(status().isAccepted());
    }

    @Test
    void answerWithoutStatusIsNotTreatedAsApproval() throws Exception {
        UUID reservation = reserveSeats(1);
        payments.respond(200, "{}");

        checkout(reservation).andExpect(status().isServiceUnavailable());

        assertThat(count("SELECT count(*) FROM orders")).isZero();
    }

    @Test
    void repeatedCheckoutReturnsTheSameOrder() throws Exception {
        UUID reservation = reserveSeats(1);

        UUID first = orderId(checkout(reservation));
        UUID second = orderId(checkout(reservation));

        assertThat(second).isEqualTo(first);
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
        assertThat(outbox(Topics.ORDERS_AUTHORIZED)).hasSize(1);
    }

    @Test
    void simultaneousCheckoutsCreateOneOrder() throws Exception {
        UUID reservation = reserveSeats(1);
        CyclicBarrier bothInPayment = new CyclicBarrier(2);
        payments.duringAuthorization(() -> {
            try {
                bothInPayment.await(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<UUID> call = () -> orderId(checkout(reservation));
            Future<UUID> first = pool.submit(call);
            Future<UUID> second = pool.submit(call);
            assertThat(second.get()).isEqualTo(first.get());
        }
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
        assertThat(outbox(Topics.ORDERS_AUTHORIZED)).hasSize(1);
    }

    @Test
    void reservationExpiredDuringPaymentCreatesNoOrder() throws Exception {
        UUID reservation = reserveSeats(1);
        payments.duringAuthorization(() -> {
            jdbc.sql("UPDATE seat SET status = 'AVAILABLE', reservation_id = NULL WHERE reservation_id = ?")
                    .param(reservation).update();
            jdbc.sql("UPDATE reservation SET status = 'EXPIRED' WHERE id = ?").param(reservation).update();
        });

        checkout(reservation).andExpect(status().isConflict());

        assertThat(count("SELECT count(*) FROM orders")).isZero();
        assertThat(outbox(Topics.ORDERS_AUTHORIZED)).isEmpty();
        assertThat(seatStatus(1)).isEqualTo("AVAILABLE");
    }

    @Test
    void expiredReservationIsNotSentToPayment() throws Exception {
        UUID reservation = reserveSeats(1);
        jdbc.sql("UPDATE reservation SET status = 'EXPIRED' WHERE id = ?").param(reservation).update();

        checkout(reservation).andExpect(status().isConflict());

        assertThat(payments.requests()).isEmpty();
    }

    @Test
    void unknownIdsGiveNotFound() throws Exception {
        UUID unknown = new UUID(0, 0);

        checkout(unknown).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/{id}", unknown)).andExpect(status().isNotFound());
    }

    @Test
    void requiresCardToken() throws Exception {
        UUID reservation = reserveSeats(1);

        mvc.perform(post("/api/reservations/{id}/checkout", reservation)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}
