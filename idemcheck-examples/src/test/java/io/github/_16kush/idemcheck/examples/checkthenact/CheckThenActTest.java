package io.github._16kush.idemcheck.examples.checkthenact;

import static org.assertj.core.api.Assertions.assertThat;

import io.github._16kush.idemcheck.core.ProbeDiff;
import io.github._16kush.idemcheck.examples.ExampleTest;
import io.github._16kush.idemcheck.junit5.IdemcheckRun;
import io.github._16kush.idemcheck.junit5.IdempotencyTest;
import java.util.Map;

class CheckThenActTest extends ExampleTest {

    private static final String BODY = "{\"item\":\"book\",\"amountCents\":1500}";

    @IdempotencyTest(runs = 3)
    void checkingFirstChargesOncePerCopyEvenWithAUniqueKey(IdemcheckRun run) throws Exception {
        String key = newKey();

        ProbeDiff diff = diff(rowsFor(key, "charge_order_broken", "gateway_charge"),
                () -> shoot(run, post("/check-then-act/broken/orders", key, BODY), 8));

        assertThat(diff.delta("charge_order_broken")).isEqualTo(1);
        assertThat(diff.delta("gateway_charge")).isGreaterThan(1);
    }

    @IdempotencyTest(runs = 3)
    void claimingTheKeyFirstChargesOnce(IdemcheckRun run) throws Exception {
        String key = newKey();

        ProbeDiff diff = diff(rowsFor(key, "charge_order_fixed", "gateway_charge"),
                () -> shoot(run, post("/check-then-act/fixed/orders", key, BODY), 8));

        assertThat(diff.mismatches(Map.of("charge_order_fixed", 1L, "gateway_charge", 1L))).isEmpty();
    }
}
