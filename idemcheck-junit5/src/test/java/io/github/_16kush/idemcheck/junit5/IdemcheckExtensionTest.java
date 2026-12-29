package io.github._16kush.idemcheck.junit5;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectMethod;

import io.github._16kush.idemcheck.core.Fault;
import io.github._16kush.idemcheck.core.InjectionPoint;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.junit.platform.testkit.engine.EngineTestKit;
import org.junit.platform.testkit.engine.Event;
import org.junit.platform.testkit.engine.Events;

class IdemcheckExtensionTest {

    /** Run by the test kit below, not by Surefire (it skips nested classes). */
    static class Samples {

        static final Set<Long> SEEN = ConcurrentHashMap.newKeySet();

        @IdempotencyTest(runs = 5)
        void fiveSeeds(IdemcheckRun run) {
            SEEN.add(run.seed());
        }

        @IdempotencyTest(seed = 42)
        void fixedSeed(IdemcheckRun run) {
            SEEN.add(run.seed());
        }

        @IdempotencyTest(seed = 42)
        void failing(IdemcheckRun run) {
            run.timeline().record(0, "http", "200", Map.of("Authorization", "Bearer s3cr3t"));
            run.timeline().record(1, "http", "200");
            throw new AssertionError("payment rows: expected 1, got 2");
        }
    }

    private static Events run(String method) {
        Samples.SEEN.clear();
        return EngineTestKit.engine("junit-jupiter")
                .selectors(selectMethod(Samples.class, method, IdemcheckRun.class.getName()))
                .execute()
                .testEvents();
    }

    @Test
    void eachRunGetsItsOwnSeed() {
        Events events = run("fiveSeeds");

        events.assertStatistics(s -> s.started(5).succeeded(5));
        assertThat(Samples.SEEN).hasSize(5).doesNotContain(0L);
    }

    @Test
    void aFixedSeedRunsOnceWithThatSeed() {
        Events events = run("fixedSeed");

        events.assertStatistics(s -> s.started(1).succeeded(1));
        assertThat(Samples.SEEN).containsExactly(42L);
        assertThat(events.started().stream().map(e -> e.getTestDescriptor().getDisplayName()))
                .containsExactly("seed 42");
    }

    @Test
    void aFailureCarriesTheSeedTheReplayLineAndTheRedactedTimeline() {
        Events events = run("failing");

        events.assertStatistics(s -> s.failed(1));
        Throwable failure = events.failed().stream().map(Event::getPayload).findFirst().orElseThrow()
                .flatMap(p -> p instanceof org.junit.platform.engine.TestExecutionResult r ? r.getThrowable() : java.util.Optional.empty())
                .orElseThrow();

        assertThat(failure).hasMessage("payment rows: expected 1, got 2");
        assertThat(failure.getSuppressed()).singleElement().satisfies(info -> assertThat(info.getMessage())
                .contains("failing failed with seed 42")
                .contains("@IdempotencyTest(seed = 42L)")
                .contains("-Didemcheck.seed=42")
                .contains("Authorization=[REDACTED]")
                .doesNotContain("s3cr3t"));
    }

    @Test
    void theSystemPropertyOverridesTheAnnotation() throws Exception {
        IdempotencyTest config = Samples.class.getDeclaredMethod("fiveSeeds", IdemcheckRun.class)
                .getAnnotation(IdempotencyTest.class);

        assertThat(IdemcheckExtension.seeds(config, "77").boxed().toList()).containsExactly(77L);
        assertThat(IdemcheckExtension.seeds(config, null).count()).isEqualTo(5);
    }

    @Test
    void theRunBuildsTheSameScheduleAndPlanFromItsSeed() {
        IdemcheckRun a = new IdemcheckRun(9, io.github._16kush.idemcheck.core.Redactor.defaults());
        IdemcheckRun b = new IdemcheckRun(9, io.github._16kush.idemcheck.core.Redactor.defaults());

        assertThat(a.schedule(6)).isEqualTo(b.schedule(6));
        assertThat(a.faults(10, new Fault.Crash(InjectionPoint.AFTER_COMMIT, 0)).faults())
                .isEqualTo(b.faults(10, new Fault.Crash(InjectionPoint.AFTER_COMMIT, 0)).faults());
        assertThat(List.of(a.seed(), b.seed())).containsOnly(9L);
    }
}
