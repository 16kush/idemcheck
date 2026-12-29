package io.github._16kush.idemcheck.examples.unique;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.idemcheck.core.ProbeDiff;
import io.github._16kush.idemcheck.examples.ExampleTest;
import io.github._16kush.idemcheck.http.Shooter;
import io.github._16kush.idemcheck.junit5.IdemcheckRun;
import io.github._16kush.idemcheck.junit5.IdempotencyTest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

class UniqueKeyTest extends ExampleTest {

    private static final String BODY = "{\"item\":\"book\",\"amountCents\":1500}";

    @IdempotencyTest(runs = 3)
    void withoutAUniqueKeyEightCopiesBookSeveralOrders(IdemcheckRun run) throws Exception {
        String key = newKey();

        ProbeDiff diff = diff(rowsFor(key, "unique_order_broken"),
                () -> shoot(run, post("/unique/broken/orders", key, BODY), 8));

        assertThat(diff.delta("unique_order_broken")).isGreaterThan(1);
    }

    @IdempotencyTest(runs = 3)
    void withAUniqueKeyEightCopiesBookOneOrder(IdemcheckRun run) throws Exception {
        String key = newKey();
        AtomicReference<List<Shooter.Result>> results = new AtomicReference<>();

        ProbeDiff diff = diff(rowsFor(key, "unique_order_fixed"),
                () -> results.set(shoot(run, post("/unique/fixed/orders", key, BODY), 8)));

        assertThat(diff.mismatches(Map.of("unique_order_fixed", 1L))).isEmpty();
        assertThat(results.get()).extracting(Shooter.Result::status).containsOnly(200, 201).containsOnlyOnce(201);
        assertThat(results.get()).extracting(Shooter.Result::body).containsOnly(results.get().get(0).body());
    }
}
