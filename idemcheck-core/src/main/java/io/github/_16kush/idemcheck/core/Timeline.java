package io.github._16kush.idemcheck.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * What each request did, in the order it happened. Thread-safe.
 *
 * <p>Attributes are redacted as they are recorded, so a secret never sits in memory waiting
 * for a reporter to remember to hide it.
 */
public final class Timeline {

    private final Redactor redactor;
    private final AtomicLong sequence = new AtomicLong();
    private final ConcurrentLinkedQueue<Event> events = new ConcurrentLinkedQueue<>();

    public Timeline(Redactor redactor) {
        this.redactor = redactor;
    }

    public void record(int requestId, String step, String outcome, Map<String, String> attributes) {
        events.add(new Event(sequence.incrementAndGet(), requestId, step, outcome,
                redactor.redactAll(attributes)));
    }

    public void record(int requestId, String step, String outcome) {
        record(requestId, step, outcome, Map.of());
    }

    /** Events sorted by sequence number. */
    public List<Event> events() {
        return events.stream().sorted((a, b) -> Long.compare(a.sequence(), b.sequence())).toList();
    }

    public record Event(long sequence, int requestId, String step, String outcome, Map<String, String> attributes) {

        public Event {
            attributes = Collections.unmodifiableMap(new LinkedHashMap<>(attributes));
        }
    }
}
