package io.github.mikpaszkowski.flashsale.reservation.audit;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Sprawdza, czy sprzedaż jest spójna. Uruchamiany po każdym scenariuszu obciążenia. */
@Component
class Audit {

    private final JdbcClient jdbc;

    Audit(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Report run() {
        long seatsInManyOrders = count("""
                SELECT count(*) FROM (
                    SELECT seat_id FROM order_seat WHERE active GROUP BY seat_id HAVING count(*) > 1) AS duplicated
                """);
        long ordersWithoutSeats = count("""
                SELECT count(*) FROM orders o
                WHERE o.status <> 'PAYMENT_FAILED' AND (
                    NOT EXISTS (SELECT 1 FROM order_seat os WHERE os.order_id = o.id)
                    OR EXISTS (
                        SELECT 1 FROM order_seat os JOIN seat s ON s.id = os.seat_id
                        WHERE os.order_id = o.id
                          AND (NOT os.active OR s.reservation_id IS DISTINCT FROM o.reservation_id)))
                """);
        return new Report(
                seatsInManyOrders == 0 && ordersWithoutSeats == 0,
                seatsInManyOrders,
                ordersWithoutSeats,
                count("SELECT count(*) FROM orders WHERE status = 'PAID'"),
                count("""
                        SELECT count(*) FROM orders
                        WHERE status = 'AUTHORIZED' AND created_at < now() - interval '5 minutes'
                        """),
                count("SELECT count(*) FROM outbox WHERE published_at IS NULL"));
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }

    /**
     * @param ok czy zachowane są twarde niezmienniki, czyli dwie pierwsze liczby to zera
     * @param paidWithoutTicket opłacone zamówienia bez biletu; zaraz po ruchu mogą jeszcze być w drodze
     */
    record Report(
            boolean ok,
            long seatsInManyOrders,
            long ordersWithoutSeats,
            long paidWithoutTicket,
            long authorizedOverFiveMinutes,
            long unpublishedMessages) {
    }
}
