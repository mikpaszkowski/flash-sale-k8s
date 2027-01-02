package io.github.mikpaszkowski.flashsale.paymentmock.behavior;

import java.util.Random;
import java.util.random.RandomGenerator;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Psuje odpowiedź operatora: przerwa odpowiada od razu, a błąd dopiero po opóźnieniu. */
@Component
public class FaultInjector {

    private final RandomGenerator random = new Random();
    private final LatencySampler latency = new LatencySampler(random);

    public void apply(EndpointBehavior behavior) {
        if (behavior.outage()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Operator niedostępny");
        }
        sleep(latency.sampleMs(behavior.latencyP50Ms(), behavior.latencyP99Ms()));
        if (random.nextDouble() < behavior.errorRate()) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Błąd operatora");
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Operator się zamyka", e);
        }
    }
}
