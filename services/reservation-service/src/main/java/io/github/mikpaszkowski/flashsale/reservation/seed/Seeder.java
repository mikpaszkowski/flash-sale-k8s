package io.github.mikpaszkowski.flashsale.reservation.seed;

import io.github.mikpaszkowski.flashsale.events.SeedEvent;
import io.github.mikpaszkowski.flashsale.events.SeedEvents;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Zakłada miejsca na wydarzenia startowe. Można go uruchomić wielokrotnie. */
@Component
public class Seeder {

    private final JdbcClient jdbc;

    public Seeder(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void seed() {
        for (SeedEvent event : SeedEvents.ALL) {
            for (int section = 1; section <= event.sections(); section++) {
                jdbc.sql("""
                                INSERT INTO seat (id, event_id, section_id, number, price)
                                SELECT :firstId + number - 1, :eventId, :sectionId, number, :price
                                FROM generate_series(1, :seats) number
                                ON CONFLICT (id) DO NOTHING
                                """)
                        .param("firstId", event.seatId(section, 1))
                        .param("eventId", event.id())
                        .param("sectionId", event.sectionId(section))
                        .param("price", event.price())
                        .param("seats", event.seatsPerSection())
                        .update();
            }
        }
    }
}
