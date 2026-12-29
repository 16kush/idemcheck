package io.github._16kush.idemcheck.http;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** A payment endpoint to point the proxy at: naive (books every call) or keyed on Idempotency-Key. */
final class PaymentStub implements AutoCloseable {

    private final HttpServer server;
    private final AtomicInteger booked = new AtomicInteger();
    private final Map<String, String> byKey = new ConcurrentHashMap<>();
    final Map<String, String> lastHeaders = new ConcurrentHashMap<>();

    PaymentStub(boolean idempotent) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/payments", exchange -> {
            try (exchange) {
                exchange.getRequestHeaders().forEach((k, v) -> lastHeaders.put(k.toLowerCase(), v.get(0)));
                exchange.getRequestBody().readAllBytes();
                String key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
                String body = idempotent
                        ? byKey.computeIfAbsent(key, k -> "payment " + booked.incrementAndGet())
                        : "payment " + booked.incrementAndGet();
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("X-Stub", "yes");
                exchange.sendResponseHeaders(201, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
    }

    URI uri() {
        return URI.create("http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort());
    }

    int booked() {
        return booked.get();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
