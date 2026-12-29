package io.github._16kush.idemcheck.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class SeededBarrierTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    @RepeatedTest(20)
    void requestsPassInScheduleOrderWhateverOrderTheyStart() throws Exception {
        Schedule schedule = Schedule.of(1234, 8);
        SeededBarrier barrier = new SeededBarrier(schedule, TIMEOUT);
        List<Integer> passed = Collections.synchronizedList(new ArrayList<>());

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            // Start them in the reverse of the scheduled order, to give the OS every chance to get it wrong.
            for (int i = schedule.parties() - 1; i >= 0; i--) {
                int id = schedule.order().get(i);
                futures.add(pool.submit(() -> {
                    try (var turn = barrier.awaitTurn(id)) {
                        passed.add(id);
                    }
                    return null;
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        }

        assertThat(passed).containsExactlyElementsOf(schedule.order());
    }

    @Test
    void aCrashInsideATurnStillLetsTheNextRequestGo() throws Exception {
        Schedule schedule = Schedule.of(9, 3);
        SeededBarrier barrier = new SeededBarrier(schedule, TIMEOUT);
        int crashing = schedule.order().get(0);
        List<Integer> passed = Collections.synchronizedList(new ArrayList<>());

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int id : schedule.order()) {
                futures.add(pool.submit(() -> {
                    try (var turn = barrier.awaitTurn(id)) {
                        if (id == crashing) {
                            throw new IllegalStateException("simulated crash");
                        }
                        passed.add(id);
                    }
                    return null;
                }));
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).hasMessage("simulated crash");
                }
            }
        }

        assertThat(passed).containsExactlyElementsOf(schedule.order().subList(1, 3));
    }

    @Test
    void aPartyThatNeverArrivesTimesOutTheOthers() {
        SeededBarrier barrier = new SeededBarrier(Schedule.of(5, 2), Duration.ofMillis(100));

        assertThatThrownBy(() -> barrier.awaitTurn(0))
                .isInstanceOf(SeededBarrier.BarrierTimeoutException.class)
                .hasMessageContaining("1 of 2 arrived")
                .hasMessageContaining("seed 5");
    }
}
