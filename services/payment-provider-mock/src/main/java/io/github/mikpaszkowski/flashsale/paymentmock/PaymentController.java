package io.github.mikpaszkowski.flashsale.paymentmock;

import io.github.mikpaszkowski.flashsale.paymentmock.PaymentApi.AuthorizationStatus;
import io.github.mikpaszkowski.flashsale.paymentmock.PaymentApi.AuthorizeRequest;
import io.github.mikpaszkowski.flashsale.paymentmock.PaymentApi.AuthorizeResponse;
import io.github.mikpaszkowski.flashsale.paymentmock.PaymentApi.CaptureRequest;
import io.github.mikpaszkowski.flashsale.paymentmock.PaymentApi.CaptureResponse;
import io.github.mikpaszkowski.flashsale.paymentmock.PaymentApi.CaptureStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PaymentController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    /** Karta, której operator zawsze odmawia. */
    private static final String DECLINED_TOKEN = "tok_declined";

    @PostMapping("/authorize")
    AuthorizeResponse authorize(
            @RequestHeader(IDEMPOTENCY_KEY) @NotBlank String idempotencyKey,
            @Valid @RequestBody AuthorizeRequest request) {
        if (DECLINED_TOKEN.equals(request.cardToken())) {
            return new AuthorizeResponse(null, AuthorizationStatus.DECLINED);
        }
        return new AuthorizeResponse(ProviderIds.of("auth_", idempotencyKey), AuthorizationStatus.APPROVED);
    }

    @PostMapping("/capture")
    CaptureResponse capture(
            @RequestHeader(IDEMPOTENCY_KEY) @NotBlank String idempotencyKey,
            @Valid @RequestBody CaptureRequest request) {
        return new CaptureResponse(ProviderIds.of("cap_", idempotencyKey), CaptureStatus.CAPTURED);
    }
}
