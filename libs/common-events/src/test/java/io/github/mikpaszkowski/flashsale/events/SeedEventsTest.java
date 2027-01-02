package io.github.mikpaszkowski.flashsale.events;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SeedEventsTest {

    @Test
    void hotEventHasFiftyThousandSeats() {
        SeedEvent hot = SeedEvents.ALL.getFirst();

        assertThat(hot.id()).isEqualTo(1);
        assertThat(hot.sections() * hot.seatsPerSection()).isEqualTo(50_000);
    }

    @Test
    void seatIdsAreUniqueAcrossEvents() {
        Set<Long> ids = new HashSet<>();
        int seats = 0;
        for (SeedEvent event : SeedEvents.ALL) {
            for (int section = 1; section <= event.sections(); section++) {
                for (int number = 1; number <= event.seatsPerSection(); number++) {
                    ids.add(event.seatId(section, number));
                    seats++;
                }
            }
        }

        assertThat(seats).isEqualTo(58_000);
        assertThat(ids).hasSize(58_000);
    }

    @Test
    void seatAndSectionIdsArePredictable() {
        SeedEvent hot = SeedEvents.ALL.getFirst();

        assertThat(hot.seatId(1, 1)).isEqualTo(1_000_001);
        assertThat(hot.seatId(2, 1)).isEqualTo(1_001_001);
        assertThat(hot.seatId(50, 1000)).isEqualTo(1_050_000);
        assertThat(hot.sectionId(1)).isEqualTo("S01");
        assertThat(hot.sectionId(50)).isEqualTo("S50");
    }
}
