package io.github.mikpaszkowski.flashsale.reservation;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
public class Containers {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        // Domyślne 100 połączeń Postgresa, tak jak w klastrze.
        return new PostgreSQLContainer("postgres:18.7-alpine");
    }
}
