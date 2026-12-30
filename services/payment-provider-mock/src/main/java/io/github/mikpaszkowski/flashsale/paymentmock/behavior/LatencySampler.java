package io.github.mikpaszkowski.flashsale.paymentmock.behavior;

import java.util.random.RandomGenerator;

/**
 * Losuje opóźnienie z rozkładu log-normalnego: większość odpowiedzi jest blisko p50, a nieliczne są dużo wolniejsze,
 * tak jak w prawdziwych usługach sieciowych.
 */
public class LatencySampler {

    /** Ile odchyleń standardowych dzieli medianę od 99. percentyla w rozkładzie normalnym. */
    private static final double Z_P99 = 2.3263;

    private final RandomGenerator random;

    public LatencySampler(RandomGenerator random) {
        this.random = random;
    }

    public long sampleMs(long p50, long p99) {
        if (p50 == 0) {
            return 0;
        }
        double sigma = Math.log((double) p99 / p50) / Z_P99;
        long sample = Math.round(p50 * Math.exp(sigma * random.nextGaussian()));
        return Math.min(sample, EndpointBehavior.MAX_LATENCY_MS);
    }
}
