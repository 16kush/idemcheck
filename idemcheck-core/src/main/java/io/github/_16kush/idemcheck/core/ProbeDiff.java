package io.github._16kush.idemcheck.core;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/** How many of each effect a scenario added, and where that differs from what was expected. */
public record ProbeDiff(Map<String, Long> deltas) {

    public ProbeDiff {
        deltas = Map.copyOf(deltas);
    }

    /** Effects missing from one side count as 0 there, so a key that appears only after is a pure addition. */
    public static ProbeDiff between(Map<String, Long> before, Map<String, Long> after) {
        Map<String, Long> deltas = new TreeMap<>();
        TreeSet<String> keys = new TreeSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (String key : keys) {
            deltas.put(key, after.getOrDefault(key, 0L) - before.getOrDefault(key, 0L));
        }
        return new ProbeDiff(deltas);
    }

    public long delta(String key) {
        return deltas.getOrDefault(key, 0L);
    }

    /** Every effect whose delta is not the expected one; effects not named in {@code expected} must be 0. */
    public List<Mismatch> mismatches(Map<String, Long> expected) {
        TreeSet<String> keys = new TreeSet<>(deltas.keySet());
        keys.addAll(expected.keySet());
        return keys.stream()
                .map(key -> new Mismatch(key, expected.getOrDefault(key, 0L), delta(key)))
                .filter(m -> m.expected() != m.actual())
                .toList();
    }

    public record Mismatch(String effect, long expected, long actual) {

        @Override
        public String toString() {
            return effect + ": expected " + expected + ", got " + actual;
        }
    }
}
