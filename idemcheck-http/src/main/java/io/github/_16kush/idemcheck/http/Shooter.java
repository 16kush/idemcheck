package io.github._16kush.idemcheck.http;

import io.github._16kush.idemcheck.core.Schedule;
import io.github._16kush.idemcheck.core.SeededBarrier;
import io.github._16kush.idemcheck.core.Timeline;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Sends copies of one request at the same time, as a double-clicking user or a retrying gateway
 * would.
 *
 * <p>The schedule fixes the order in which the copies are released onto the wire. It does not fix
 * the order the server reads them in: the network and the server's threads still decide that,
 * which is the point of running many seeds.
 */
public final class Shooter {

    private final HttpClient client;
    private final Timeline timeline;
    private final Duration timeout;

    public Shooter(HttpClient client, Timeline timeline, Duration timeout) {
        this.client = client;
        this.timeline = timeline;
        this.timeout = timeout;
    }

    /** One result per copy, indexed by request id. */
    public List<Result> fire(HttpRequest request, Schedule schedule) throws InterruptedException {
        return fire(java.util.Collections.nCopies(schedule.parties(), request), schedule);
    }

    /**
     * Request {@code i} is sent as request id {@code i}. Use it to mix variants of one request,
     * such as the same idempotency key with a changed body.
     */
    public List<Result> fire(List<HttpRequest> requests, Schedule schedule) throws InterruptedException {
        if (requests.size() != schedule.parties()) {
            throw new IllegalArgumentException(requests.size() + " requests for a schedule of " + schedule.parties());
        }
        SeededBarrier barrier = new SeededBarrier(schedule, timeout);
        List<Future<Result>> futures = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int id = 0; id < schedule.parties(); id++) {
                int requestId = id;
                futures.add(pool.submit(() -> send(requests.get(requestId), requestId, barrier)));
            }
        }
        List<Result> results = new ArrayList<>();
        for (Future<Result> f : futures) {
            results.add(f.resultNow());
        }
        return results;
    }

    private Result send(HttpRequest original, int requestId, SeededBarrier barrier) throws InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(original, (name, value) -> true)
                .header(Headers.REQUEST_ID, Integer.toString(requestId))
                .timeout(timeout)
                .build();
        CompletableFuture<HttpResponse<String>> pending;
        try (var turn = barrier.awaitTurn(requestId)) {
            timeline.record(requestId, "client", "send " + request.method() + " " + request.uri().getPath(),
                    Headers.flatten(request.headers()));
            pending = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        }
        try {
            HttpResponse<String> response = pending.get();
            timeline.record(requestId, "client", "got " + response.statusCode());
            return new Result(requestId, response.statusCode(), response.body(), null);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            timeline.record(requestId, "client", "error " + cause.getClass().getSimpleName());
            return new Result(requestId, 0, null, cause);
        }
    }

    /** {@code status} is 0 and {@code failure} is set when no response arrived. */
    public record Result(int requestId, int status, String body, Throwable failure) {

        public boolean answered() {
            return failure == null;
        }
    }
}
