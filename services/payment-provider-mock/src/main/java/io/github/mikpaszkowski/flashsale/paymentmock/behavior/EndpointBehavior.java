package io.github.mikpaszkowski.flashsale.paymentmock.behavior;

/** Zachowanie jednego endpointu operatora. Niepoprawne wartości odrzuca już konstruktor. */
public record EndpointBehavior(long latencyP50Ms, long latencyP99Ms, double errorRate, boolean outage) {

    public static final long MAX_LATENCY_MS = 120_000;

    public EndpointBehavior {
        if (latencyP50Ms < 0 || latencyP50Ms > latencyP99Ms || latencyP99Ms > MAX_LATENCY_MS) {
            throw new IllegalArgumentException(
                    "Wymagane 0 <= latencyP50Ms <= latencyP99Ms <= %d, jest p50=%d, p99=%d"
                            .formatted(MAX_LATENCY_MS, latencyP50Ms, latencyP99Ms));
        }
        if (latencyP50Ms == 0 && latencyP99Ms != 0) {
            throw new IllegalArgumentException("latencyP50Ms = 0 wymaga latencyP99Ms = 0");
        }
        if (!(errorRate >= 0 && errorRate <= 1)) {
            throw new IllegalArgumentException("errorRate musi być z zakresu 0-1, jest " + errorRate);
        }
    }
}
