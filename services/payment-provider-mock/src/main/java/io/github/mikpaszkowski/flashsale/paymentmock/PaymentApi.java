package io.github.mikpaszkowski.flashsale.paymentmock;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/** Żądania i odpowiedzi operatora. Kwoty są w groszach. */
final class PaymentApi {

    private PaymentApi() {
    }

    enum AuthorizationStatus { APPROVED, DECLINED }

    enum CaptureStatus { CAPTURED }

    record AuthorizeRequest(@Positive long amount, @NotBlank String currency, @NotBlank String cardToken) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record AuthorizeResponse(String authorizationId, AuthorizationStatus status) {
    }

    record CaptureRequest(@NotBlank String authorizationId, @Positive long amount) {
    }

    record CaptureResponse(String captureId, CaptureStatus status) {
    }
}
