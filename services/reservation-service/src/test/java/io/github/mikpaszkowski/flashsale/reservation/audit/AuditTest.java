package io.github.mikpaszkowski.flashsale.reservation.audit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.mikpaszkowski.flashsale.reservation.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class AuditTest extends IntegrationTest {

    @Test
    void healthyOrdersPass() throws Exception {
        reserveSeats(1);
        checkout(reserveSeats(2)).andExpect(status().isAccepted());

        audit().andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.seatsInManyOrders").value(0))
                .andExpect(jsonPath("$.ordersWithoutSeats").value(0))
                .andExpect(jsonPath("$.paidWithoutTicket").value(0))
                .andExpect(jsonPath("$.authorizedOverFiveMinutes").value(0))
                .andExpect(jsonPath("$.unpublishedMessages").isNumber());
    }

    @Test
    void detectsOrderThatLostItsSeat() throws Exception {
        UUID order = orderId(checkout(reserveSeats(1)));
        jdbc.sql("UPDATE seat SET status = 'AVAILABLE', reservation_id = NULL WHERE id = ?").param(seat(1)).update();

        audit().andExpect(jsonPath("$.ok").value(false)).andExpect(jsonPath("$.ordersWithoutSeats").value(1));

        // Po nieudanej płatności brak miejsc jest poprawny.
        jdbc.sql("UPDATE orders SET status = 'PAYMENT_FAILED' WHERE id = ?").param(order).update();
        audit().andExpect(jsonPath("$.ok").value(true));
    }

    @Test
    void reportsStuckOrdersWithoutFailing() throws Exception {
        UUID stuck = orderId(checkout(reserveSeats(1)));
        UUID paid = orderId(checkout(reserveSeats(2)));
        jdbc.sql("UPDATE orders SET created_at = now() - interval '6 minutes' WHERE id = ?").param(stuck).update();
        jdbc.sql("UPDATE orders SET status = 'PAID' WHERE id = ?").param(paid).update();

        audit().andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.authorizedOverFiveMinutes").value(1))
                .andExpect(jsonPath("$.paidWithoutTicket").value(1));
    }

    private ResultActions audit() throws Exception {
        return mvc.perform(get("/admin/audit")).andExpect(status().isOk());
    }
}
