package io.github.mikpaszkowski.flashsale.reservation.orders;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class OrderController {

    private final CheckoutService checkout;
    private final OrderStore orders;

    OrderController(CheckoutService checkout, OrderStore orders) {
        this.checkout = checkout;
        this.orders = orders;
    }

    @PostMapping("/api/reservations/{id}/checkout")
    @ResponseStatus(HttpStatus.ACCEPTED)
    CheckoutResponse checkout(@PathVariable UUID id, @Valid @RequestBody CheckoutRequest request) {
        return new CheckoutResponse(checkout.checkout(id, request.cardToken()));
    }

    @GetMapping("/api/orders/{id}")
    OrderResponse get(@PathVariable UUID id) {
        return orders.find(id)
                .map(OrderResponse::of)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nie ma takiego zamówienia"));
    }

    record CheckoutRequest(@NotBlank String cardToken) {
    }

    record CheckoutResponse(UUID orderId) {
    }

    record OrderResponse(
            UUID id,
            UUID reservationId,
            long eventId,
            OrderStatus status,
            long amount,
            String currency,
            List<Long> seatIds) {

        static OrderResponse of(Order order) {
            return new OrderResponse(
                    order.id(),
                    order.reservationId(),
                    order.eventId(),
                    order.status(),
                    order.amount(),
                    order.currency(),
                    order.seatIds());
        }
    }
}
