package io.github.mikpaszkowski.flashsale.reservation.reservations;

import io.github.mikpaszkowski.flashsale.reservation.seats.Seat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/reservations")
class ReservationController {

    private static final int MAX_SEATS = 10;

    private final ReservationService service;
    private final ReservationStore reservations;

    ReservationController(ReservationService service, ReservationStore reservations) {
        this.service = service;
        this.reservations = reservations;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ReservationResponse reserve(
            @RequestHeader("X-Client-Id") @NotBlank @Size(max = 128) String clientId,
            @RequestBody ReservationRequest request) {
        return ReservationResponse.of(service.reserve(clientId, request.toSeatRequest()));
    }

    @GetMapping("/{id}")
    ReservationResponse get(@PathVariable UUID id) {
        return reservations.find(id)
                .map(ReservationResponse::of)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nie ma takiej rezerwacji"));
    }

    /** Albo {@code seatIds}, albo {@code sectionId} z {@code quantity}. */
    record ReservationRequest(Long eventId, List<Long> seatIds, String sectionId, Integer quantity) {

        SeatRequest toSeatRequest() {
            require(eventId != null, "Podaj eventId");
            if (seatIds != null) {
                require(sectionId == null && quantity == null, "Podaj seatIds albo sectionId z quantity, nie oba");
                require(!seatIds.isEmpty() && seatIds.size() <= MAX_SEATS, "Można zarezerwować od 1 do 10 miejsc");
                require(seatIds.stream().allMatch(Objects::nonNull), "seatIds nie może zawierać null");
                require(new HashSet<>(seatIds).size() == seatIds.size(), "Miejsca nie mogą się powtarzać");
                return new SeatRequest.Chosen(eventId, seatIds);
            }
            require(sectionId != null && quantity != null, "Podaj seatIds albo sectionId z quantity");
            require(quantity >= 1 && quantity <= MAX_SEATS, "Można zarezerwować od 1 do 10 miejsc");
            return new SeatRequest.BestAvailable(eventId, sectionId, quantity);
        }

        private static void require(boolean condition, String message) {
            if (!condition) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
            }
        }
    }

    record ReservationResponse(
            UUID id,
            long eventId,
            ReservationStatus status,
            List<SeatResponse> seats,
            long totalAmount,
            Instant expiresAt) {

        static ReservationResponse of(Reservation reservation) {
            return new ReservationResponse(
                    reservation.id(),
                    reservation.eventId(),
                    reservation.status(),
                    reservation.seats().stream().map(SeatResponse::of).toList(),
                    reservation.totalAmount(),
                    reservation.expiresAt());
        }
    }

    record SeatResponse(long id, String sectionId, int number, long price) {

        static SeatResponse of(Seat seat) {
            return new SeatResponse(seat.id(), seat.sectionId(), seat.number(), seat.price());
        }
    }
}
