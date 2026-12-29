package io.github._16kush.idemcheck.core;

import java.util.Map;

/**
 * Counts what requests have produced so far: rows in a table, messages on a topic, calls to a
 * mock. Taken before and after a scenario; {@link ProbeDiff} compares the two.
 *
 * <p>Each key names one kind of effect, for example {@code "order_event rows"}.
 */
@FunctionalInterface
public interface SideEffectProbe {

    Map<String, Long> snapshot() throws Exception;
}
