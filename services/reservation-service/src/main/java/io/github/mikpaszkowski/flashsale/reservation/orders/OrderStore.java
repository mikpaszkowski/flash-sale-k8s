package io.github.mikpaszkowski.flashsale.reservation.orders;

import io.github.mikpaszkowski.flashsale.reservation.reservations.Reservation;
import io.github.mikpaszkowski.flashsale.reservation.seats.Seat;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrderStore {

    private static final String SELECT = """
            SELECT o.*, ARRAY(SELECT seat_id FROM order_seat s WHERE s.order_id = o.id ORDER BY seat_id) AS seat_ids
            FROM orders o
            """;

    private final JdbcClient jdbc;

    public OrderStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Indeks {@code order_seat_one_active_order} odrzuci zamówienie na miejsce, które należy już do innego. */
    public void insert(UUID id, Reservation reservation, String currency, String authorizationId) {
        jdbc.sql("""
                        INSERT INTO orders
                            (id, reservation_id, event_id, client_id, status, amount, currency, authorization_id)
                        VALUES (:id, :reservationId, :eventId, :clientId, 'AUTHORIZED', :amount, :currency, :authorizationId)
                        """)
                .param("id", id)
                .param("reservationId", reservation.id())
                .param("eventId", reservation.eventId())
                .param("clientId", reservation.clientId())
                .param("amount", reservation.totalAmount())
                .param("currency", currency)
                .param("authorizationId", authorizationId)
                .update();
        for (Seat seat : reservation.seats()) {
            jdbc.sql("INSERT INTO order_seat (order_id, seat_id) VALUES (:orderId, :seatId)")
                    .param("orderId", id)
                    .param("seatId", seat.id())
                    .update();
        }
    }

    public Optional<Order> find(UUID id) {
        return jdbc.sql(SELECT + "WHERE o.id = :id").param("id", id).query(OrderStore::map).optional();
    }

    /** Blokuje zamówienie do końca transakcji, żeby zdarzenia o nim obsługiwać po kolei. */
    public Optional<Order> lock(UUID id) {
        return jdbc.sql(SELECT + "WHERE o.id = :id FOR UPDATE OF o").param("id", id).query(OrderStore::map).optional();
    }

    public void updateStatus(UUID id, OrderStatus status) {
        jdbc.sql("UPDATE orders SET status = :status, updated_at = now() WHERE id = :id")
                .param("id", id)
                .param("status", status.name())
                .update();
    }

    /** Miejsca przestają należeć do zamówienia i mogą trafić do następnego. */
    public void releaseSeats(UUID id) {
        jdbc.sql("UPDATE order_seat SET active = false WHERE order_id = :id").param("id", id).update();
    }

    public Optional<Order> findByReservation(UUID reservationId) {
        return jdbc.sql(SELECT + "WHERE o.reservation_id = :reservationId")
                .param("reservationId", reservationId)
                .query(OrderStore::map)
                .optional();
    }

    private static Order map(ResultSet row, int rowNumber) throws SQLException {
        return new Order(
                row.getObject("id", UUID.class),
                row.getObject("reservation_id", UUID.class),
                row.getLong("event_id"),
                row.getString("client_id"),
                OrderStatus.valueOf(row.getString("status")),
                row.getLong("amount"),
                row.getString("currency"),
                List.of((Long[]) row.getArray("seat_ids").getArray()));
    }
}
