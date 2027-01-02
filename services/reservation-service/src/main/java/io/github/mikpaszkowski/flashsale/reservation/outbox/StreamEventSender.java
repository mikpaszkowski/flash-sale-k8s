package io.github.mikpaszkowski.flashsale.reservation.outbox;

import java.nio.charset.StandardCharsets;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

/** Wysyła przez Spring Cloud Stream. Na potwierdzenie czeka dzięki ustawieniu {@code producer.sync: true}. */
@Component
class StreamEventSender implements EventSender {

    private final StreamBridge stream;

    StreamEventSender(StreamBridge stream) {
        this.stream = stream;
    }

    @Override
    public void send(String topic, String key, String payload) {
        boolean accepted = stream.send(topic, MessageBuilder
                .withPayload(payload.getBytes(StandardCharsets.UTF_8))
                .setHeader(KafkaHeaders.KEY, key.getBytes(StandardCharsets.UTF_8))
                .setHeader(MessageHeaders.CONTENT_TYPE, MimeTypeUtils.APPLICATION_JSON)
                .build());
        if (!accepted) {
            throw new IllegalStateException("Zdarzenie nie zostało wysłane do " + topic);
        }
    }
}
