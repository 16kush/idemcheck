package io.github._16kush.idemcheck.examples.payload;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.idemcheck.examples.ExampleTest;
import io.github._16kush.idemcheck.http.Shooter;
import io.github._16kush.idemcheck.junit5.IdemcheckRun;
import io.github._16kush.idemcheck.junit5.IdempotencyTest;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;

/**
 * Four copies of a book order and four of a laptop order under one key, released together in the
 * run's seeded order. Exactly one order may be booked, and nobody may be told their other order
 * went through.
 */
class PayloadHashTest extends ExampleTest {

    private static final String BOOK = "{\"item\":\"book\",\"amountCents\":1500}";
    private static final String LAPTOP = "{\"item\":\"laptop\",\"amountCents\":129900}";

    @IdempotencyTest(runs = 3)
    void lookingOnlyAtTheKeyTellsTheOtherOrderItWentThrough(IdemcheckRun run) throws Exception {
        String key = newKey();
        List<Shooter.Result> results = mixed(run, "/payload-hash/broken/orders", key);

        assertThat(rows(key, "hash_order_broken")).isEqualTo(1);
        assertThat(results).extracting(Shooter.Result::status).containsOnly(200, 201);
        assertThat(results).extracting(Shooter.Result::body).containsOnly(results.get(0).body());
    }

    @IdempotencyTest(runs = 3)
    void hashingTheRequestRejectsTheOtherOrder(IdemcheckRun run) throws Exception {
        String key = newKey();
        List<Shooter.Result> results = mixed(run, "/payload-hash/fixed/orders", key);

        assertThat(rows(key, "hash_order_fixed")).isEqualTo(1);
        long winners = results.stream().filter(r -> r.status() == 201).count();
        long rejected = results.stream().filter(r -> r.status() == 422).count();
        assertThat(winners).isEqualTo(1);
        // The winner's three copies replay it; the other request's four copies are refused.
        assertThat(rejected).isEqualTo(4);
    }

    private List<Shooter.Result> mixed(IdemcheckRun run, String path, String key) throws InterruptedException {
        List<HttpRequest> requests = List.of(
                post(path, key, BOOK), post(path, key, LAPTOP), post(path, key, BOOK), post(path, key, LAPTOP),
                post(path, key, BOOK), post(path, key, LAPTOP), post(path, key, BOOK), post(path, key, LAPTOP));
        return new Shooter(http, run.timeline(), Duration.ofSeconds(30)).fire(requests, run.schedule(requests.size()));
    }

    private long rows(String key, String table) throws Exception {
        return rowsFor(key, table).snapshot().get(table);
    }
}
