package io.github.mikpaszkowski.flashsale.reservation.payments;

import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param readTimeout ile czekać na odpowiedź; {@code null} oznacza czekanie bez końca */
@Validated
@ConfigurationProperties("payment")
public record PaymentProperties(@NotNull URI baseUrl, Duration readTimeout) {
}
