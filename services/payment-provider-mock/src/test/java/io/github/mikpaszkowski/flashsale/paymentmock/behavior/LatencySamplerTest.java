package io.github.mikpaszkowski.flashsale.paymentmock.behavior;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Random;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

class LatencySamplerTest {

    private final LatencySampler sampler = new LatencySampler(new Random(42));

    @Test
    void matchesConfiguredPercentiles() {
        long[] sorted = LongStream.generate(() -> sampler.sampleMs(100, 1000)).limit(100_000).sorted().toArray();

        assertThat(sorted[50_000]).isBetween(95L, 105L);
        assertThat(sorted[99_000]).isBetween(930L, 1070L);
    }

    @Test
    void zeroMeansNoLatency() {
        assertThat(sampler.sampleMs(0, 0)).isZero();
    }

    @Test
    void constantWhenPercentilesAreEqual() {
        assertThat(sampler.sampleMs(50, 50)).isEqualTo(50);
    }

    @Test
    void neverExceedsMaximum() {
        long max = LongStream.generate(() -> sampler.sampleMs(60_000, 120_000)).limit(10_000).max().orElseThrow();

        assertThat(max).isEqualTo(120_000);
    }
}
