package io.github._16kush.idemcheck.junit5;

import io.github._16kush.idemcheck.core.Fault;
import io.github._16kush.idemcheck.core.FaultPlan;
import io.github._16kush.idemcheck.core.Redactor;
import io.github._16kush.idemcheck.core.Schedule;
import io.github._16kush.idemcheck.core.Timeline;
import java.util.List;

/** One run of an {@link IdempotencyTest}: its seed, and a timeline the extension prints on failure. */
public final class IdemcheckRun {

    private final long seed;
    private final Timeline timeline;

    IdemcheckRun(long seed, Redactor redactor) {
        this.seed = seed;
        this.timeline = new Timeline(redactor);
    }

    public long seed() {
        return seed;
    }

    public Timeline timeline() {
        return timeline;
    }

    public Schedule schedule(int requests) {
        return Schedule.of(seed, requests);
    }

    /** Faults with {@code onCall} 0 get their call picked from this run's seed. */
    public FaultPlan faults(int calls, Fault... faults) {
        return FaultPlan.of(seed, calls, List.of(faults));
    }
}
