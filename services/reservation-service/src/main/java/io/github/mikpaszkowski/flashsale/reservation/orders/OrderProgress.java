package io.github.mikpaszkowski.flashsale.reservation.orders;

import io.github.mikpaszkowski.flashsale.events.InventoryChanged;
import io.github.mikpaszkowski.flashsale.events.PaymentCompleted;
import io.github.mikpaszkowski.flashsale.events.PaymentFailed;
import io.github.mikpaszkowski.flashsale.events.SeatChange;
import io.github.mikpaszkowski.flashsale.events.TicketIssued;
import io.github.mikpaszkowski.flashsale.events.Topics;
import io.github.mikpaszkowski.flashsale.reservation.outbox.Outbox;
import io.github.mikpaszkowski.flashsale.reservation.seats.SeatStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Prowadzi zamówienie dalej na podstawie zdarzeń. Zdarzenia mogą się powtarzać i przychodzić w innej kolejności,
 * bo pochodzą z różnych topików.
 */
@Service
@Transactional
public class OrderProgress {

    private static final Logger log = LoggerFactory.getLogger(OrderProgress.class);

    private final JdbcClient jdbc;
    private final OrderStore orders;
    private final SeatStore seats;
    private final Outbox outbox;

    public OrderProgress(JdbcClient jdbc, OrderStore orders, SeatStore seats, Outbox outbox) {
        this.jdbc = jdbc;
        this.orders = orders;
        this.seats = seats;
        this.outbox = outbox;
    }

    public void paymentCompleted(PaymentCompleted event) {
        Optional<Order> order = take(event.messageId(), event.orderId());
        if (order.isEmpty()) {
            return;
        }
        switch (order.get().status()) {
            case AUTHORIZED -> {
                orders.updateStatus(event.orderId(), OrderStatus.PAID);
                publish(event.eventId(), seats.sell(order.get().reservationId()));
            }
            // Bilet wyprzedził płatność: status jest już dalej, ale miejsca trzeba jeszcze oznaczyć jako sprzedane.
            case TICKET_ISSUED -> publish(event.eventId(), seats.sell(order.get().reservationId()));
            case PAID, PAYMENT_FAILED -> ignored(event, order.get());
        }
    }

    public void paymentFailed(PaymentFailed event) {
        Optional<Order> order = take(event.messageId(), event.orderId());
        if (order.isEmpty()) {
            return;
        }
        if (order.get().status() != OrderStatus.AUTHORIZED) {
            ignored(event, order.get());
            return;
        }
        orders.updateStatus(event.orderId(), OrderStatus.PAYMENT_FAILED);
        orders.releaseSeats(event.orderId());
        publish(event.eventId(), seats.release(order.get().reservationId()));
    }

    public void ticketIssued(TicketIssued event) {
        Optional<Order> order = take(event.messageId(), event.orderId());
        if (order.isEmpty()) {
            return;
        }
        switch (order.get().status()) {
            case AUTHORIZED, PAID -> orders.updateStatus(event.orderId(), OrderStatus.TICKET_ISSUED);
            case TICKET_ISSUED, PAYMENT_FAILED -> ignored(event, order.get());
        }
    }

    /** Zwraca zablokowane zamówienie albo nic, gdy zdarzenie było już obsłużone lub dotyczy nieznanego zamówienia. */
    private Optional<Order> take(UUID messageId, UUID orderId) {
        int added = jdbc.sql("INSERT INTO processed_message (message_id) VALUES (:id) ON CONFLICT DO NOTHING")
                .param("id", messageId)
                .update();
        if (added == 0) {
            return Optional.empty();
        }
        Optional<Order> order = orders.lock(orderId);
        if (order.isEmpty()) {
            log.warn("Zdarzenie {} dotyczy nieznanego zamówienia {}", messageId, orderId);
        }
        return order;
    }

    private void publish(long eventId, List<SeatChange> changes) {
        if (changes.isEmpty()) {
            return;
        }
        UUID messageId = UUID.randomUUID();
        outbox.add(Topics.INVENTORY_CHANGED, eventId, messageId,
                new InventoryChanged(messageId, Instant.now(), eventId, changes));
    }

    private static void ignored(Object event, Order order) {
        log.warn("Pomijam {} dla zamówienia {} w stanie {}",
                event.getClass().getSimpleName(), order.id(), order.status());
    }
}
