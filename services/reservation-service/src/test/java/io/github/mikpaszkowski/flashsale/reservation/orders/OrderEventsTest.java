package io.github.mikpaszkowski.flashsale.reservation.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import io.github.mikpaszkowski.flashsale.events.PaymentCompleted;
import io.github.mikpaszkowski.flashsale.events.PaymentFailed;
import io.github.mikpaszkowski.flashsale.events.TicketIssued;
import io.github.mikpaszkowski.flashsale.events.Topics;
import io.github.mikpaszkowski.flashsale.reservation.IntegrationTest;
import io.github.mikpaszkowski.flashsale.reservation.TestKafka;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrderEventsTest extends IntegrationTest {

    @Autowired
    private TestKafka kafka;

    @Test
    void completedPaymentSellsSeats() throws Exception {
        UUID order = orderId(checkout(reserveSeats(1, 2)));

        kafka.send(Topics.PAYMENTS_COMPLETED, "1", completed(order));

        awaitOrder(order, "PAID");
        assertThat(seatStatus(1)).isEqualTo("SOLD");
        assertThat(seatStatus(2)).isEqualTo("SOLD");
        String change = outbox(Topics.INVENTORY_CHANGED).getLast();
        assertThat(JsonPath.<List<String>>read(change, "$.seats[*].status")).containsExactly("SOLD", "SOLD");
        assertThat(JsonPath.<List<Integer>>read(change, "$.seats[*].version")).containsExactly(2, 2);
    }

    @Test
    void failedPaymentReturnsSeatsToSale() throws Exception {
        UUID order = orderId(checkout(reserveSeats(1)));

        kafka.send(Topics.PAYMENTS_FAILED, "1", failed(order));

        awaitOrder(order, "PAYMENT_FAILED");
        assertThat(seatStatus(1)).isEqualTo("AVAILABLE");
        String change = outbox(Topics.INVENTORY_CHANGED).getLast();
        assertThat(JsonPath.<String>read(change, "$.seats[0].status")).isEqualTo("AVAILABLE");
        // To samo miejsce może kupić ktoś inny.
        awaitOrder(orderId(checkout(reserveSeats(1))), "AUTHORIZED");
    }

    @Test
    void issuedTicketFinishesOrder() throws Exception {
        UUID order = orderId(checkout(reserveSeats(1)));
        kafka.send(Topics.PAYMENTS_COMPLETED, "1", completed(order));
        awaitOrder(order, "PAID");

        kafka.send(Topics.TICKETS_ISSUED, "1", issued(order));

        awaitOrder(order, "TICKET_ISSUED");
    }

    @Test
    void ticketArrivingBeforePaymentDoesNotMoveOrderBack() throws Exception {
        UUID order = orderId(checkout(reserveSeats(1)));

        kafka.send(Topics.TICKETS_ISSUED, "1", issued(order));
        awaitOrder(order, "TICKET_ISSUED");
        PaymentCompleted payment = completed(order);
        kafka.send(Topics.PAYMENTS_COMPLETED, "1", payment);

        awaitProcessed(payment.messageId());
        assertThat(orderStatus(order)).isEqualTo("TICKET_ISSUED");
        assertThat(seatStatus(1)).isEqualTo("SOLD");
    }

    @Test
    void repeatedMessageHasNoEffect() throws Exception {
        UUID order = orderId(checkout(reserveSeats(1)));
        PaymentFailed payment = failed(order);
        kafka.send(Topics.PAYMENTS_FAILED, "1", payment);
        awaitOrder(order, "PAYMENT_FAILED");
        UUID next = reserveSeats(1);
        int changes = outbox(Topics.INVENTORY_CHANGED).size();

        kafka.send(Topics.PAYMENTS_FAILED, "1", payment);
        // Następna wiadomość z tej samej partycji: gdy jest obsłużona, powtórka też już była.
        PaymentFailed marker = failed(UUID.randomUUID());
        kafka.send(Topics.PAYMENTS_FAILED, "1", marker);
        awaitProcessed(marker.messageId());

        assertThat(seatStatus(1)).isEqualTo("HELD");
        assertThat(reservationStatus(next)).isEqualTo("HELD");
        assertThat(outbox(Topics.INVENTORY_CHANGED)).hasSize(changes);
    }

    @Test
    void failureAfterSuccessfulPaymentIsIgnored() throws Exception {
        UUID order = orderId(checkout(reserveSeats(1)));
        kafka.send(Topics.PAYMENTS_COMPLETED, "1", completed(order));
        awaitOrder(order, "PAID");

        PaymentFailed late = failed(order);
        kafka.send(Topics.PAYMENTS_FAILED, "1", late);

        awaitProcessed(late.messageId());
        assertThat(orderStatus(order)).isEqualTo("PAID");
        assertThat(seatStatus(1)).isEqualTo("SOLD");
    }

    /** Podczas wdrażania nowa wersja innej usługi może już wysyłać pola, których ta jeszcze nie zna. */
    @Test
    void unknownFieldInMessageIsIgnored() throws Exception {
        UUID order = orderId(checkout(reserveSeats(1)));

        kafka.sendJson(Topics.PAYMENTS_COMPLETED, "1", """
                {"messageId":"%s","occurredAt":"2027-01-02T12:00:00Z","orderId":"%s","eventId":1,"clientId":"client-1",
                 "seatIds":[1000001],"amount":12000,"currency":"PLN","captureId":"cap_1","newField":"x"}
                """.formatted(UUID.randomUUID(), order));

        awaitOrder(order, "PAID");
    }

    private void awaitOrder(UUID order, String status) {
        await().untilAsserted(() -> assertThat(orderStatus(order)).isEqualTo(status));
    }

    private void awaitProcessed(UUID messageId) {
        await().untilAsserted(() -> assertThat(
                count("SELECT count(*) FROM processed_message WHERE message_id = ?", messageId)).isEqualTo(1));
    }

    private String orderStatus(UUID order) {
        return jdbc.sql("SELECT status FROM orders WHERE id = ?").param(order).query(String.class).single();
    }

    private static PaymentCompleted completed(UUID order) {
        return new PaymentCompleted(
                UUID.randomUUID(), Instant.now(), order, 1, "client-1", List.of(seat(1)), 12_000, "PLN", "cap_1");
    }

    private static PaymentFailed failed(UUID order) {
        return new PaymentFailed(UUID.randomUUID(), Instant.now(), order, 1, "declined");
    }

    private static TicketIssued issued(UUID order) {
        return new TicketIssued(UUID.randomUUID(), Instant.now(), order, 1, List.of(seat(1)));
    }
}
