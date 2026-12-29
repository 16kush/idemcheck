package io.github._16kush.idemcheck.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.InjectionPoint;
import io.github._16kush.idemcheck.core.RequestContext;
import io.github._16kush.idemcheck.core.Timeline;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A reverse proxy on localhost that sits between the test and the service.
 *
 * <p>With a {@code Crash} at {@link InjectionPoint#AFTER_HANDLER_BEFORE_RESPONSE} it forwards the
 * request, lets the service finish, then closes the connection without answering. The client sees
 * a network error for a request that in fact succeeded: the HTTP twin of a crash after commit.
 *
 * <p>Built on the JDK's own {@code HttpServer} and {@code HttpClient}, so it adds no dependencies.
 * It is a test tool: it buffers whole bodies and listens on the loopback address only.
 */
public final class FaultProxy implements AutoCloseable {

    private final HttpServer server;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final HttpClient upstreamClient = HttpClient.newHttpClient();
    private final URI upstream;
    private final FaultPlan plan;
    private final Timeline timeline;

    private FaultProxy(URI upstream, FaultPlan plan, Timeline timeline) throws IOException {
        this.upstream = upstream;
        this.plan = plan;
        this.timeline = timeline;
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::handle);
        server.setExecutor(executor);
    }

    public static FaultProxy start(URI upstream, FaultPlan plan, Timeline timeline) throws IOException {
        FaultProxy proxy = new FaultProxy(upstream, plan, timeline);
        proxy.server.start();
        return proxy;
    }

    /** Where the test should send its requests instead of the service. */
    public URI uri() {
        InetSocketAddress address = server.getAddress();
        return URI.create("http://" + address.getHostString() + ":" + address.getPort());
    }

    private void handle(HttpExchange exchange) throws IOException {
        int request = requestId(exchange.getRequestHeaders());
        try (exchange) {
            HttpResponse<byte[]> response = forward(exchange);
            if (plan.next(InjectionPoint.AFTER_HANDLER_BEFORE_RESPONSE).isPresent()) {
                timeline.record(request, "proxy", "drop " + response.statusCode() + " response");
                return; // closing without sendResponseHeaders drops the connection
            }
            exchange.getResponseHeaders().putAll(Map.copyOf(response.headers().map()));
            exchange.getResponseHeaders().keySet().removeIf(name -> !Headers.forwarded(name));
            byte[] body = response.body();
            exchange.sendResponseHeaders(response.statusCode(), body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private HttpResponse<byte[]> forward(HttpExchange exchange) throws IOException, InterruptedException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        HttpRequest.Builder builder = HttpRequest.newBuilder(upstream.resolve(exchange.getRequestURI().toString()))
                .method(exchange.getRequestMethod(), HttpRequest.BodyPublishers.ofByteArray(body));
        exchange.getRequestHeaders().forEach((name, values) -> {
            if (Headers.forwarded(name)) {
                values.forEach(v -> builder.header(name, v));
            }
        });
        return upstreamClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static int requestId(Map<String, List<String>> headers) {
        List<String> values = headers.get(Headers.REQUEST_ID);
        if (values == null || values.isEmpty()) {
            return RequestContext.NONE;
        }
        try {
            return Integer.parseInt(values.get(0));
        } catch (NumberFormatException e) {
            return RequestContext.NONE;
        }
    }

    @Override
    public void close() {
        server.stop(0);
        executor.close();
        upstreamClient.close();
    }
}
