package io.github._16kush.idemcheck.core;

import static io.github._16kush.idemcheck.core.InjectionPoint.AFTER_COMMIT;
import static io.github._16kush.idemcheck.core.InjectionPoint.BEFORE_COMMIT;
import static io.github._16kush.idemcheck.core.InjectionPoint.BEFORE_SEND;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class FaultPlanTest {

    @Test
    void aFaultFiresOnItsCallAndNoOther() {
        FaultPlan plan = FaultPlan.of(1, 5, List.of(new Fault.Crash(AFTER_COMMIT, 3)));

        List<Optional<Fault>> seen = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            seen.add(plan.next(AFTER_COMMIT));
        }

        assertThat(seen).extracting(Optional::isPresent).containsExactly(false, false, true, false, false);
    }

    @Test
    void callsAreCountedPerPoint() {
        FaultPlan plan = FaultPlan.of(1, 5, List.of(new Fault.Crash(AFTER_COMMIT, 1)));

        assertThat(plan.next(BEFORE_COMMIT)).isEmpty();
        assertThat(plan.next(AFTER_COMMIT)).isPresent();
    }

    @Test
    void theSeedPicksTheSameCallEveryTime() {
        List<Fault> open = List.of(new Fault.Crash(AFTER_COMMIT, 0), new Fault.Duplicate(BEFORE_SEND, 0));

        assertThat(FaultPlan.of(99, 10, open).faults()).isEqualTo(FaultPlan.of(99, 10, open).faults());
        assertThat(FaultPlan.of(99, 10, open).faults())
                .allSatisfy(f -> assertThat(f.onCall()).isBetween(1, 10));
    }

    @Test
    void exactlyOneOfManyConcurrentCallsGetsTheFault() throws Exception {
        FaultPlan plan = FaultPlan.of(3, 200, List.of(new Fault.Crash(BEFORE_COMMIT, 0)));
        AtomicInteger hits = new AtomicInteger();

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                futures.add(pool.submit(() -> plan.next(BEFORE_COMMIT).ifPresent(f -> hits.incrementAndGet())));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        }

        assertThat(hits).hasValue(1);
    }

    @Test
    void aDuplicateAwayFromASendIsRejected() {
        assertThatThrownBy(() -> new Fault.Duplicate(BEFORE_COMMIT, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("BEFORE_COMMIT");
    }

    @Test
    void theEmptyPlanNeverFires() {
        FaultPlan plan = FaultPlan.none();

        for (InjectionPoint point : InjectionPoint.values()) {
            assertThat(plan.next(point)).isEmpty();
        }
    }
}
