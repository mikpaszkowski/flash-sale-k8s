package io.github.mikpaszkowski.flashsale.reservation;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import tools.jackson.databind.json.JsonMapper;

/** Zwykły klient Kafki, niezależny od Spring Cloud Stream: udaje inne usługi. */
public final class TestKafka implements AutoCloseable {

    private final String servers;
    private final KafkaProducer<String, String> producer;
    private final JsonMapper json = JsonMapper.builder().build();

    TestKafka(String servers) {
        this.servers = servers;
        this.producer = new KafkaProducer<>(
                Map.of("bootstrap.servers", servers), new StringSerializer(), new StringSerializer());
    }

    public void send(String topic, String key, Object event) {
        sendJson(topic, key, json.writeValueAsString(event));
    }

    public void sendJson(String topic, String key, String value) {
        try {
            producer.send(new ProducerRecord<>(topic, key, value)).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Czyta topik od początku, aż trafi na wiadomość zawierającą podany tekst. */
    public ConsumerRecord<String, String> await(String topic, String text) {
        Map<String, Object> config = Map.of(
                "bootstrap.servers", servers, "group.id", UUID.randomUUID().toString(), "auto.offset.reset", "earliest");
        List<String> seen = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> message : consumer.poll(Duration.ofMillis(250))) {
                    if (message.value().contains(text)) {
                        return message;
                    }
                    seen.add(message.value());
                }
            }
        }
        throw new AssertionError("Brak wiadomości z '" + text + "' w " + topic + ", są: " + seen);
    }

    @Override
    public void close() {
        producer.close();
    }
}
