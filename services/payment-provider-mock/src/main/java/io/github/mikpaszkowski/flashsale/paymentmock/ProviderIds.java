package io.github.mikpaszkowski.flashsale.paymentmock;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Identyfikator wynika wprost z klucza idempotencji. Ponowione żądanie dostaje ten sam wynik także po restarcie
 * poda, więc mock nie musi pamiętać obsłużonych płatności.
 */
final class ProviderIds {

    private ProviderIds() {
    }

    static String of(String prefix, String idempotencyKey) {
        byte[] seed = (prefix + idempotencyKey).getBytes(StandardCharsets.UTF_8);
        return prefix + UUID.nameUUIDFromBytes(seed);
    }
}
