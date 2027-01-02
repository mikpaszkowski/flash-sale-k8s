package io.github.mikpaszkowski.flashsale.reservation;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Zastępuje payment-service prawdziwym serwerem HTTP, żeby testy obejmowały też sieć i timeouty. */
public final class PaymentStub {

    public record Request(String idempotencyKey, String body) {
    }

    private final HttpServer server;
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private volatile int status;
    private volatile String body;
    private volatile Runnable duringAuthorization;

    PaymentStub() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/authorizations", exchange -> {
            String received = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new Request(exchange.getRequestHeaders().getFirst("Idempotency-Key"), received));
            duringAuthorization.run();
            byte[] response = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        reset();
    }

    void reset() {
        requests.clear();
        duringAuthorization = () -> { };
        approve();
    }

    public void approve() {
        respond(200, """
                {"authorizationId":"auth_1","status":"APPROVED"}""");
    }

    public void decline() {
        respond(200, """
                {"status":"DECLINED"}""");
    }

    public void respond(int status, String body) {
        this.status = status;
        this.body = body;
    }

    /** Kod wykonywany po przyjęciu żądania, a przed odpowiedzią. */
    public void duringAuthorization(Runnable action) {
        this.duringAuthorization = action;
    }

    public List<Request> requests() {
        return requests;
    }

    public URI uri() {
        return URI.create("http://localhost:" + server.getAddress().getPort());
    }
}
