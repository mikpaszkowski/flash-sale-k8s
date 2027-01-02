package io.github.mikpaszkowski.flashsale.reservation.seed;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mikpaszkowski.flashsale.events.SeedEvents;
import io.github.mikpaszkowski.flashsale.reservation.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SeederTest extends IntegrationTest {

    @Autowired
    private Seeder seeder;

    @Test
    void createsAllSeatsAndCanRunTwice() {
        jdbc.sql("TRUNCATE seat CASCADE").update();

        seeder.seed();
        seeder.seed();

        assertThat(count("SELECT count(*) FROM seat")).isEqualTo(58_000);
        var hot = SeedEvents.ALL.getFirst();
        assertThat(count("SELECT count(*) FROM seat WHERE id = ? AND section_id = ? AND number = 1000 AND price = ?",
                hot.seatId(50, 1000), hot.sectionId(50), hot.price())).isEqualTo(1);
    }
}
