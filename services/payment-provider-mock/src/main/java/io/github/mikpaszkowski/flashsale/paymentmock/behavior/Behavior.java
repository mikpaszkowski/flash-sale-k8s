package io.github.mikpaszkowski.flashsale.paymentmock.behavior;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Zachowanie całego operatora. Wartości startowe pochodzą z konfiguracji {@code mock.behavior.*}. */
@ConfigurationProperties("mock.behavior")
public record Behavior(EndpointBehavior authorize, EndpointBehavior capture) {
}
