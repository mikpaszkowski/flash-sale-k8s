package io.github.mikpaszkowski.flashsale.reservation;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Profiles;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ReservationServiceApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(ReservationServiceApplication.class, args);
        if (context.getEnvironment().acceptsProfiles(Profiles.of("seed"))) {
            // Seed działa jako jednorazowy Job, więc proces musi się skończyć.
            System.exit(SpringApplication.exit(context));
        }
    }
}
