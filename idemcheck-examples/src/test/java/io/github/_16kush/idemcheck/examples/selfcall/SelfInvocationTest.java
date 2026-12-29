package io.github._16kush.idemcheck.examples.selfcall;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.idemcheck.core.ProbeDiff;
import io.github._16kush.idemcheck.examples.ExampleTest;
import io.github._16kush.idemcheck.junit5.IdemcheckRun;
import io.github._16kush.idemcheck.junit5.IdempotencyTest;
import java.net.http.HttpRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;

/** One request whose ledger step fails, then the client's retry with the same key. */
class SelfInvocationTest extends ExampleTest {

    private static final String BODY = "{\"item\":\"book\",\"amountCents\":1500}";

    @Autowired
    Ledger ledger;

    @IdempotencyTest(runs = 3)
    void aSelfCallSkipsTheTransactionSoTheRetryReplaysAnUnbookedOrder(IdemcheckRun run) throws Exception {
        String key = newKey();
        List<Integer> statuses = new ArrayList<>();

        ProbeDiff diff = diff(rowsFor(key, "selfcall_order_broken", "ledger_entry"),
                () -> statuses.addAll(failThenRetry(run, post("/self-invocation/broken/orders", key, BODY))));

        assertThat(statuses).containsExactly(500, 200);
        assertThat(diff.mismatches(Map.of("selfcall_order_broken", 1L, "ledger_entry", 1L)))
                .extracting(Object::toString).containsExactly("ledger_entry: expected 1, got 0");
    }

    @IdempotencyTest(runs = 3)
    void throughTheProxyTheFailureRollsBackAndTheRetryBooks(IdemcheckRun run) throws Exception {
        String key = newKey();
        List<Integer> statuses = new ArrayList<>();

        ProbeDiff diff = diff(rowsFor(key, "selfcall_order_fixed", "ledger_entry"),
                () -> statuses.addAll(failThenRetry(run, post("/self-invocation/fixed/orders", key, BODY))));

        assertThat(statuses).containsExactly(500, 201);
        assertThat(diff.mismatches(Map.of("selfcall_order_fixed", 1L, "ledger_entry", 1L))).isEmpty();
    }

    private List<Integer> failThenRetry(IdemcheckRun run, HttpRequest request) throws InterruptedException {
        ledger.failNext(1);
        List<Integer> statuses = new ArrayList<>();
        for (int attempt = 0; attempt < 2; attempt++) {
            statuses.add(shoot(run, request, 1).get(0).status());
        }
        return statuses;
    }
}
