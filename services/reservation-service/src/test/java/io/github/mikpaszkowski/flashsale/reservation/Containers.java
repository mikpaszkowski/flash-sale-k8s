package io.github.mikpaszkowski.flashsale.reservation;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
public class Containers {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        // Domyślne 100 połączeń Postgresa, tak jak w klastrze.
        return new PostgreSQLContainer("postgres:18.7-alpine");
    }

    @Bean
    KafkaContainer kafka() {
        return new KafkaContainer("apache/kafka:4.3.2");
    }

    /** Spring Cloud Stream nie korzysta z {@code @ServiceConnection}, więc adres idzie zwykłym ustawieniem. */
    @Bean
    DynamicPropertyRegistrar kafkaAddress(KafkaContainer kafka) {
        return registry -> registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Bean
    TestKafka testKafka(KafkaContainer kafka) {
        return new TestKafka(kafka.getBootstrapServers());
    }
}
