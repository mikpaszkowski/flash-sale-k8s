package io.github.mikpaszkowski.flashsale.events;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

class EventsJsonTest {

    private static final UUID MESSAGE = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ORDER = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final Instant NOW = Instant.parse("2027-01-02T12:00:00Z");

    private final JsonMapper json = JsonMapper.builder().build();

    static Stream<Object> events() {
        return Stream.of(
                new InventoryChanged(MESSAGE, NOW, 1, List.of(new SeatChange(1_000_001, "S01", SeatStatus.HELD, 3))),
                new OrderAuthorized(MESSAGE, NOW, ORDER, 1, "client", List.of(1L, 2L), 24000, "PLN", "auth_1"),
                new PaymentCompleted(MESSAGE, NOW, ORDER, 1, "client", List.of(1L, 2L), 24000, "PLN", "cap_1"),
                new PaymentFailed(MESSAGE, NOW, ORDER, 1, "declined"),
                new TicketIssued(MESSAGE, NOW, ORDER, 1, List.of(1L, 2L)));
    }

    @ParameterizedTest
    @MethodSource("events")
    void survivesJsonRoundTrip(Object event) {
        assertThat(json.readValue(json.writeValueAsString(event), event.getClass())).isEqualTo(event);
    }

    @Test
    void timeIsReadableText() {
        String text = json.writeValueAsString(new PaymentFailed(MESSAGE, NOW, ORDER, 1, "declined"));

        assertThat(text).contains("\"occurredAt\":\"2027-01-02T12:00:00Z\"");
    }
}
