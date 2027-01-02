package io.github.mikpaszkowski.flashsale.reservation;

import io.github.mikpaszkowski.flashsale.reservation.seats.LockingStrategy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("reservation")
public record ReservationProperties(
        @NotNull Duration holdDuration,
        @NotNull @Valid Locking locking,
        @NotNull @Valid Outbox outbox,
        @NotNull @Valid Expiry expiry) {

    public record Locking(@NotNull LockingStrategy strategy, @Positive int maxAttempts) {
    }

    public record Outbox(@NotNull Duration interval, @Positive int batchSize) {
    }

    public record Expiry(@NotNull Duration interval, @Positive int batchSize) {
    }
}
