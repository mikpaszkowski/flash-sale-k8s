package io.github.mikpaszkowski.flashsale.reservation.orders;

import io.github.mikpaszkowski.flashsale.events.PaymentCompleted;
import io.github.mikpaszkowski.flashsale.events.PaymentFailed;
import io.github.mikpaszkowski.flashsale.events.TicketIssued;
import java.util.function.Consumer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Odbiorcy zdarzeń z Kafki. Topiki i grupę przypisuje im {@code spring.cloud.stream.bindings} w konfiguracji. */
@Configuration(proxyBeanMethods = false)
@Profile("!seed")
class OrderEventsConfiguration {

    @Bean
    Consumer<PaymentCompleted> paymentCompleted(OrderProgress progress) {
        return progress::paymentCompleted;
    }

    @Bean
    Consumer<PaymentFailed> paymentFailed(OrderProgress progress) {
        return progress::paymentFailed;
    }

    @Bean
    Consumer<TicketIssued> ticketIssued(OrderProgress progress) {
        return progress::ticketIssued;
    }
}
