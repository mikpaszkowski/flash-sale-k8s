package io.github.mikpaszkowski.flashsale.reservation.payments;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import io.github.mikpaszkowski.flashsale.reservation.payments.PaymentResult.Failed;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class PaymentClientTest {

    @Test
    void slowPaymentEndsWithTimeoutWhenLimitIsSet() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.start();
        try {
            assertThat(authorize(server.getAddress().getPort())).isEqualTo(new Failed(true));
        } finally {
            release.countDown();
            server.stop(0);
        }
    }

    @Test
    void unreachablePaymentIsNotATimeout() throws Exception {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            freePort = socket.getLocalPort();
        }

        assertThat(authorize(freePort)).isEqualTo(new Failed(false));
    }

    private static PaymentResult authorize(int port) {
        PaymentProperties properties =
                new PaymentProperties(URI.create("http://localhost:" + port), Duration.ofMillis(200));
        return new PaymentClient(RestClient.builder(), properties).authorize(UUID.randomUUID(), 100, "PLN", "tok_ok");
    }
}
