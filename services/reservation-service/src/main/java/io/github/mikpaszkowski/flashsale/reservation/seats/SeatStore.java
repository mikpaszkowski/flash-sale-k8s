package io.github.mikpaszkowski.flashsale.reservation.seats;

import io.github.mikpaszkowski.flashsale.events.SeatChange;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SeatStore {

    private static final String SELECT =
            "SELECT id, event_id, section_id, number, price, status, version FROM seat ";

    private final JdbcClient jdbc;

    public SeatStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Seat> find(Collection<Long> ids) {
        return jdbc.sql(SELECT + "WHERE id IN (:ids) ORDER BY id").param("ids", ids).query(Seat.class).list();
    }

    public int countExisting(long eventId, Collection<Long> ids) {
        return jdbc.sql("SELECT count(*) FROM seat WHERE event_id = :eventId AND id IN (:ids)")
                .param("eventId", eventId)
                .param("ids", ids)
                .query(Integer.class)
                .single();
    }

    public int countAvailable(long eventId, String sectionId) {
        return jdbc.sql("""
                        SELECT count(*) FROM seat
                        WHERE event_id = :eventId AND section_id = :sectionId AND status = 'AVAILABLE'
                        """)
                .param("eventId", eventId)
                .param("sectionId", sectionId)
                .query(Integer.class)
                .single();
    }

    public boolean sectionExists(long eventId, String sectionId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM seat WHERE event_id = :eventId AND section_id = :sectionId)")
                .param("eventId", eventId)
                .param("sectionId", sectionId)
                .query(Boolean.class)
                .single();
    }

    /**
     * Odczytuje wskazane miejsca z blokadą według strategii. Stała kolejność po {@code id} zapobiega zakleszczeniom
     * dwóch transakcji, które chcą tych samych miejsc.
     */
    public List<Seat> lock(Collection<Long> ids, LockingStrategy strategy) {
        return jdbc.sql(SELECT + "WHERE id IN (:ids) ORDER BY id " + strategy.sql())
                .param("ids", ids)
                .query(Seat.class)
                .list();
    }

    /** Odczytuje pierwsze wolne miejsca w sektorze z blokadą według strategii. */
    public List<Seat> lockAvailable(long eventId, String sectionId, int quantity, LockingStrategy strategy) {
        return jdbc.sql(SELECT + """
                        WHERE event_id = :eventId AND section_id = :sectionId AND status = 'AVAILABLE'
                        ORDER BY id LIMIT :quantity
                        """ + strategy.sql())
                .param("eventId", eventId)
                .param("sectionId", sectionId)
                .param("quantity", quantity)
                .query(Seat.class)
                .list();
    }

    /**
     * Zajmuje odczytane wcześniej miejsca. Warunek na {@code version} wykrywa, że ktoś zmienił miejsce po odczycie.
     *
     * @throws SeatConflictException gdy choć jedno miejsce zmieniło się w międzyczasie; transakcję trzeba wycofać
     */
    public List<SeatChange> hold(List<Seat> seats, UUID reservationId) {
        List<SeatChange> changes = new ArrayList<>();
        for (Seat seat : seats) {
            changes.add(jdbc.sql("""
                            UPDATE seat SET status = 'HELD', reservation_id = :reservationId, version = version + 1
                            WHERE id = :id AND version = :version AND status = 'AVAILABLE'
                            RETURNING id AS seat_id, section_id, status, version
                            """)
                    .param("reservationId", reservationId)
                    .param("id", seat.id())
                    .param("version", seat.version())
                    .query(SeatChange.class)
                    .optional()
                    .orElseThrow(SeatConflictException::new));
        }
        return changes;
    }

    /** Zwalnia zajęte miejsca rezerwacji. Sprzedanych nie rusza. */
    public List<SeatChange> release(UUID reservationId) {
        return jdbc.sql("""
                        UPDATE seat SET status = 'AVAILABLE', reservation_id = NULL, version = version + 1
                        WHERE reservation_id = :reservationId AND status = 'HELD'
                        RETURNING id AS seat_id, section_id, status, version
                        """)
                .param("reservationId", reservationId)
                .query(SeatChange.class)
                .list();
    }

    public List<SeatChange> sell(UUID reservationId) {
        return jdbc.sql("""
                        UPDATE seat SET status = 'SOLD', version = version + 1
                        WHERE reservation_id = :reservationId AND status = 'HELD'
                        RETURNING id AS seat_id, section_id, status, version
                        """)
                .param("reservationId", reservationId)
                .query(SeatChange.class)
                .list();
    }
}
