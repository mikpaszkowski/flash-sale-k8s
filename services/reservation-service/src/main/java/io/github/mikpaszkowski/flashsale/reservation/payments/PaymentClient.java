package io.github.mikpaszkowski.flashsale.reservation.payments;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.github.mikpaszkowski.flashsale.reservation.payments.PaymentResult.Approved;
import io.github.mikpaszkowski.flashsale.reservation.payments.PaymentResult.Declined;
import io.github.mikpaszkowski.flashsale.reservation.payments.PaymentResult.Failed;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Synchroniczne wywołanie payment-service. Wątek klienta czeka na odpowiedź. */
@Component
public class PaymentClient {

    private static final Logger log = LoggerFactory.getLogger(PaymentClient.class);

    private final RestClient http;

    public PaymentClient(RestClient.Builder builder, PaymentProperties properties) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build());
        if (properties.readTimeout() != null) {
            requests.setReadTimeout(properties.readTimeout());
        }
        this.http = builder.baseUrl(properties.baseUrl()).requestFactory(requests).build();
    }

    public PaymentResult authorize(UUID reservationId, long amount, String currency, String cardToken) {
        try {
            AuthorizationResponse response = http.post()
                    .uri("/authorizations")
                    .header("Idempotency-Key", reservationId.toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new AuthorizationRequest(amount, currency, cardToken))
                    .retrieve()
                    .body(AuthorizationResponse.class);
            return toResult(reservationId, response);
        } catch (RestClientResponseException e) {
            log.warn("Autoryzacja rezerwacji {} nieudana: HTTP {}", reservationId, e.getStatusCode().value());
            return new Failed(e.getStatusCode().isSameCodeAs(HttpStatus.GATEWAY_TIMEOUT));
        } catch (RestClientException e) {
            log.warn("Autoryzacja rezerwacji {} nieudana: {}", reservationId, e.getMessage());
            return new Failed(e.getCause() instanceof HttpTimeoutException);
        }
    }

    private static PaymentResult toResult(UUID reservationId, AuthorizationResponse response) {
        if (response != null && "DECLINED".equals(response.status())) {
            return new Declined();
        }
        if (response != null && "APPROVED".equals(response.status()) && response.authorizationId() != null) {
            return new Approved(response.authorizationId());
        }
        log.error("Niezrozumiała odpowiedź płatności dla rezerwacji {}: {}", reservationId, response);
        return new Failed(false);
    }

    record AuthorizationRequest(long amount, String currency, String cardToken) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AuthorizationResponse(String authorizationId, String status) {
    }
}
