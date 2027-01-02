package io.github.mikpaszkowski.flashsale.reservation.reservations;

import io.github.mikpaszkowski.flashsale.reservation.seats.Seat;
import io.github.mikpaszkowski.flashsale.reservation.seats.SeatStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ReservationStore {

    private final JdbcClient jdbc;
    private final SeatStore seats;

    public ReservationStore(JdbcClient jdbc, SeatStore seats) {
        this.jdbc = jdbc;
        this.seats = seats;
    }

    /** Termin liczy baza, żeby różnice zegarów między podami nie miały znaczenia. */
    public Reservation insert(UUID id, long eventId, String clientId, List<Seat> reserved, Duration holdDuration) {
        return jdbc.sql("""
                        INSERT INTO reservation (id, event_id, client_id, status, seat_ids, total_amount, expires_at)
                        VALUES (:id, :eventId, :clientId, 'HELD', :seatIds, :totalAmount,
                                now() + make_interval(secs => :holdSeconds))
                        RETURNING *
                        """)
                .param("id", id)
                .param("eventId", eventId)
                .param("clientId", clientId)
                .param("seatIds", reserved.stream().map(Seat::id).toArray(Long[]::new))
                .param("totalAmount", reserved.stream().mapToLong(Seat::price).sum())
                .param("holdSeconds", (double) holdDuration.toMillis() / 1000)
                .query(this::map)
                .single();
    }

    public Optional<Reservation> find(UUID id) {
        return jdbc.sql("SELECT * FROM reservation WHERE id = :id").param("id", id).query(this::map).optional();
    }

    /** Blokuje rezerwację do końca transakcji, żeby checkout i wygasanie nie zmieniły jej jednocześnie. */
    public Optional<Reservation> lock(UUID id) {
        return jdbc.sql("SELECT * FROM reservation WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(this::map)
                .optional();
    }

    public void markCheckedOut(UUID id) {
        jdbc.sql("UPDATE reservation SET status = 'CHECKED_OUT' WHERE id = :id").param("id", id).update();
    }

    public void markExpired(UUID id) {
        jdbc.sql("UPDATE reservation SET status = 'EXPIRED' WHERE id = :id").param("id", id).update();
    }

    /** Po terminie i bez checkoutu. Gdy inna replika już je obsługuje, zapytanie czeka na jej wynik. */
    public List<Expired> lockExpired(int limit) {
        return jdbc.sql("""
                        SELECT id, event_id FROM reservation
                        WHERE status = 'HELD' AND expires_at < now()
                        ORDER BY expires_at, id LIMIT :limit FOR UPDATE
                        """)
                .param("limit", limit)
                .query(Expired.class)
                .list();
    }

    public record Expired(UUID id, long eventId) {
    }

    private Reservation map(ResultSet row, int rowNumber) throws SQLException {
        List<Long> seatIds = List.of((Long[]) row.getArray("seat_ids").getArray());
        return new Reservation(
                row.getObject("id", UUID.class),
                row.getLong("event_id"),
                row.getString("client_id"),
                ReservationStatus.valueOf(row.getString("status")),
                seats.find(seatIds),
                row.getLong("total_amount"),
                row.getObject("expires_at", OffsetDateTime.class).toInstant());
    }
}
