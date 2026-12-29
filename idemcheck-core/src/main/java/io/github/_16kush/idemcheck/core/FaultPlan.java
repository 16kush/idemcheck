package io.github._16kush.idemcheck.core;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Decides which call at which injection point gets a fault.
 *
 * <p>Proxies call {@link #next(InjectionPoint)} each time a request passes a point. Calls are
 * counted per point across all requests; a fault fires on exactly one call number. When the
 * test leaves the call number to the seed ({@code onCall == 0}), it is drawn once, here, from
 * 1..{@code calls}, so the same seed always picks the same call. Thread-safe.
 */
public final class FaultPlan {

    private final long seed;
    private final List<Fault> faults;
    private final Map<InjectionPoint, AtomicInteger> calls = new EnumMap<>(InjectionPoint.class);

    private FaultPlan(long seed, List<Fault> faults) {
        this.seed = seed;
        this.faults = List.copyOf(faults);
        for (InjectionPoint point : InjectionPoint.values()) {
            calls.put(point, new AtomicInteger());
        }
    }

    /** A plan with no faults: every call goes through. */
    public static FaultPlan none() {
        return new FaultPlan(0, List.of());
    }

    /**
     * @param seed  picks the call number of faults that leave it open
     * @param calls how many calls each point will see, the range a seeded call number is drawn from
     */
    public static FaultPlan of(long seed, int calls, List<Fault> faults) {
        if (calls < 1) {
            throw new IllegalArgumentException("calls must be at least 1, got " + calls);
        }
        SplittableRandom random = new SplittableRandom(seed);
        List<Fault> resolved = new ArrayList<>(faults.size());
        for (Fault fault : faults) {
            int onCall = fault.onCall() == 0 ? 1 + random.nextInt(calls) : fault.onCall();
            resolved.add(switch (fault) {
                case Fault.Crash c -> new Fault.Crash(c.point(), onCall);
                case Fault.Duplicate d -> new Fault.Duplicate(d.point(), onCall);
            });
        }
        return new FaultPlan(seed, resolved);
    }

    public long seed() {
        return seed;
    }

    /** The faults with every call number filled in. */
    public List<Fault> faults() {
        return faults;
    }

    /** Counts one more call at {@code point} and returns the fault planned for it, if any. */
    public Optional<Fault> next(InjectionPoint point) {
        int call = calls.get(point).incrementAndGet();
        return faults.stream()
                .filter(f -> f.point() == point && f.onCall() == call)
                .findFirst();
    }
}
