package io.github._16kush.idemcheck.core;

import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

/**
 * The logical order in which requests pass a barrier, fixed by a seed.
 *
 * <p>This is the only thing the seed controls. Threads still run whenever the JVM and the OS
 * decide; the barrier makes them take turns in this order at the points that matter.
 *
 * @param seed  the seed the order was derived from, printed on failure so the run can be replayed
 * @param order request ids 0..parties-1, in the order they get their turn
 */
public record Schedule(long seed, List<Integer> order) {

    public Schedule {
        order = List.copyOf(order);
    }

    /** A Fisher-Yates shuffle of 0..parties-1 driven by {@code seed}: same seed, same order. */
    public static Schedule of(long seed, int parties) {
        if (parties < 1) {
            throw new IllegalArgumentException("parties must be at least 1, got " + parties);
        }
        int[] ids = IntStream.range(0, parties).toArray();
        SplittableRandom random = new SplittableRandom(seed);
        for (int i = parties - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int swap = ids[i];
            ids[i] = ids[j];
            ids[j] = swap;
        }
        return new Schedule(seed, IntStream.of(ids).boxed().toList());
    }

    public int parties() {
        return order.size();
    }
}
