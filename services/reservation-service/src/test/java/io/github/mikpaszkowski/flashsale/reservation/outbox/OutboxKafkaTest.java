package io.github.mikpaszkowski.flashsale.reservation.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import io.github.mikpaszkowski.flashsale.events.Topics;
import io.github.mikpaszkowski.flashsale.reservation.IntegrationTest;
import io.github.mikpaszkowski.flashsale.reservation.TestKafka;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OutboxKafkaTest extends IntegrationTest {

    @Autowired
    private TestKafka kafka;

    @Test
    void sendsOrderToKafkaWithEventIdAsKey() throws Exception {
        UUID order = orderId(checkout(reserveSeats(1)));

        var message = kafka.await(Topics.ORDERS_AUTHORIZED, order.toString());

        assertThat(message.key()).isEqualTo("1");
        assertThat(JsonPath.<String>read(message.value(), "$.orderId")).isEqualTo(order.toString());
        await().untilAsserted(() ->
                assertThat(count("SELECT count(*) FROM outbox WHERE published_at IS NULL")).isZero());
    }

    @Test
    void sendsInventoryChange() throws Exception {
        reserveSeats(39);

        var message = kafka.await(Topics.INVENTORY_CHANGED, "1000039");

        assertThat(message.key()).isEqualTo("1");
        assertThat(JsonPath.<String>read(message.value(), "$.seats[0].status")).isEqualTo("HELD");
    }
}
